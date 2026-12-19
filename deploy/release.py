"""Ubuntu 24.04 的单实例发布。由管理员在服务器本地执行，不管理 DNS 或现有 Caddy。"""
import argparse
import hashlib
import json
import os
import re
import shutil
import socket
import subprocess
import tempfile
import time
import urllib.request
from pathlib import Path
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
HOME = Path('/opt/student-registration')
LIVE = HOME / 'current'
PREVIOUS = HOME / 'previous'
LOGS = Path('/var/log/student-registration')
CONFIG = Path('/etc/student-registration')
TC = Path('/opt/tomcat10')
JAVA = Path('/usr/lib/jvm/java-17-openjdk-amd64/bin/java')
SERVICE = 'student-registration.service'
UNIT = Path('/etc/systemd/system') / SERVICE
USER = 'student-reg'
API = 'http://127.0.0.1:8080/student-registration/api/'
WAR = HERE.parent / 'target/student-registration.war'
ENV_FILE = CONFIG / 'student-registration.env'


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def version(directory):
    with ZipFile(directory / 'tomcat/webapps/student-registration.war') as archive:
        return archive.read('WEB-INF/classes/release.txt').decode().strip()


def verify():
    require(WAR.is_file(), '请先执行 mvn clean package 或将已核验的 WAR 放入 target')
    with ZipFile(WAR) as archive:
        require(archive.testzip() is None, 'WAR 文件损坏')
        files = set(archive.namelist())
        require({'index.html', 'app.js', 'config.js', 'styles.css', 'campus.css',
                 'assets/campus.webp', 'assets/title.webp', 'assets/emblem.webp',
                 'assets/lights.webp', 'assets/grounds.webp', 'js/shared/pdf-export.js',
                 'vendor/jspdf.umd.min.js', 'vendor/noto-sans-sc.ttf',
                 'js/navigation.js', 'js/pages/student.js', 'js/pages/teacher.js', 'js/pages/admin.js',
                 'WEB-INF/web.xml', 'WEB-INF/classes/release.txt'} <= files, 'WAR 内容不完整')
        release = archive.read('WEB-INF/classes/release.txt').decode().strip()
        require(re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9.-]+', release), '版本编号无效')
        require(archive.read('release.txt').decode().strip() == release, '前后端版本不一致')
    return release


def install_release():
    label = verify()
    fingerprint = hashlib.sha256(WAR.read_bytes()).hexdigest()[:12]
    dest = HOME / 'releases' / (label + '-' + fingerprint)
    require(not dest.exists(), '相同 WAR 已存在，请核对当前版本')
    root = Path(tempfile.mkdtemp(dir=dest.parent))
    (root / 'tomcat/webapps').mkdir(parents=True)
    (root / 'tomcat/conf').mkdir()
    shutil.copyfile(WAR, root / 'tomcat/webapps/student-registration.war')
    shutil.copyfile(HERE / 'server.xml', root / 'tomcat/conf/server.xml')
    for name in ['web.xml', 'catalina.properties', 'context.xml']:
        shutil.copyfile(TC / 'conf' / name, root / 'tomcat/conf' / name)
    # release 只包含公开资源和程序。不得把数据库、初始凭据或日志放到这里。
    for p in [root, *root.rglob('*')]:
        p.chmod(0o755 if p.is_dir() else 0o644)
    root.rename(dest)
    return dest


def link(target, path):
    tmp = HOME / ('.' + path.name + '-' + str(time.time_ns()))
    tmp.symlink_to(target)
    os.replace(tmp, path)


def ctl(*args):
    subprocess.run(['systemctl', *args], check=True)


def health(label):
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for _ in range(40):
        try:
            with client.open(API+'health', timeout=2) as response:
                r = json.load(response)
            if r.get('status') == 'ok' and r.get('storage') == 'database' and r.get('release') == label:
                print('HEALTH OK', label)
                return True
        except (OSError, ValueError):
            pass
        time.sleep(1)
    return False


def first():
    require(not HOME.exists() and not UNIT.exists() and not LOGS.exists(),
            '已有项目目录或服务，请核对后使用 update。')
    require(ENV_FILE.is_file(), '请先按部署说明配置 MySQL 环境文件')
    with socket.socket() as s:
        s.bind(('127.0.0.1',8080))
    (HOME / 'releases').mkdir(parents=True)
    LOGS.mkdir(mode=0o700)
    shutil.chown(LOGS, USER, USER)
    dest = install_release()
    shutil.copyfile(HERE/'site.caddy', CONFIG/'site.caddy')
    shutil.copyfile(HERE/SERVICE, UNIT)
    link(dest, LIVE)
    ctl('daemon-reload')
    ctl('enable','--now',SERVICE)
    require(health(version(dest)), '请核对 journalctl -u student-registration，勿反复初始化')


def switch(rollback):
    require(LIVE.is_symlink() and ENV_FILE.is_file(), '未找到现有服务或配置文件')
    old = LIVE.resolve(strict=True)
    require(old.parent == HOME/'releases', '当前版本路径异常')
    if rollback:
        require(PREVIOUS.is_symlink(), '没有可用的上一版本')
        new = PREVIOUS.resolve(strict=True)
        require(new.parent == old.parent and new != old, '上一版本路径异常')
    else:
        require(UNIT.read_bytes() == (HERE/SERVICE).read_bytes(), '服务配置已变化，请先人工核对')
        new = install_release()
    require(health(version(old)), '原服务未通过健康检查，暂不切换')
    ctl('stop',SERVICE)
    try:
        link(new, LIVE)
        ctl('start',SERVICE)
        if not health(version(new)):
            raise RuntimeError('新版本健康检查失败')
        link(old, PREVIOUS)
    except Exception:
        ctl('stop',SERVICE)
        link(old, LIVE)
        ctl('start',SERVICE)
        require(health(version(old)), '原版本未恢复，保留数据库和备份，请人工核对')
        raise


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['verify','install','update','rollback'])
    args = parser.parse_args()
    label = verify()
    print('VERIFIED',label,flush=True)
    if args.action == 'verify':
        return
    import fcntl
    import pwd
    require(os.geteuid()==0,'需要由服务器管理员执行')
    require(JAVA.is_file() and all((TC/file).is_file() for file in (
        'lib/servlet-api.jar','bin/bootstrap.jar','bin/tomcat-juli.jar','conf/web.xml',
        'conf/context.xml','conf/catalina.properties')),'请先安装 Java 17 并准备 /opt/tomcat10')
    info = subprocess.check_output([JAVA,'-cp',TC/'lib/catalina.jar','org.apache.catalina.util.ServerInfo'], text=True)
    require('Apache Tomcat/10.1.' in info, '请提供 Tomcat 10.1')
    require(pwd.getpwnam(USER).pw_uid != 0, '必须使用非 root 服务用户')
    os.umask(0o022)
    with open('/run/student-registration-release.lock','a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if args.action == 'install':
            first()
        else:
            switch(args.action == 'rollback')


if __name__ == '__main__':
    main()
