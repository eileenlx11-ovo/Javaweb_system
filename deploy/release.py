"""Ubuntu 24.04 的单实例发布。由管理员在服务器本地执行，不管理 DNS 或现有 Caddy。"""
import argparse
import fcntl
import getpass
import hashlib
import json
import os
import pwd
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
HOME = Path('/opt/student-registration')
LIVE = HOME / 'current'
PREVIOUS = HOME / 'previous'
STATE = Path('/var/lib/student-registration')
DB = STATE / 'db/student-registration.mv.db'
LOGS = Path('/var/log/student-registration')
CONFIG = Path('/etc/student-registration')
TC = Path('/opt/tomcat9')
JAVA = Path('/usr/lib/jvm/java-17-openjdk-amd64/bin/java')
SERVICE = 'student-registration.service'
UNIT = Path('/etc/systemd/system') / SERVICE
USER = 'student-reg'
API = 'http://127.0.0.1:8080/student-registration/api/'
STAGE_ORIGIN = 'http://127.0.0.1:18281'


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def version(directory):
    value = (directory / 'web/release.txt').read_text().strip()
    require(re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9.-]+-[0-9a-f]{12}', value), '版本编号无效')
    return value


def verify():
    for line in (HERE / 'SHA256SUMS').read_text().splitlines():
        expected, name = line.split('  ', 1)
        f = (HERE / name).resolve()
        require(f.is_relative_to(HERE) and f.is_file() and
                hashlib.sha256(f.read_bytes()).hexdigest() == expected, '文件校验失败 ' + name)
    return version(HERE / 'release')


def install_release():
    label = verify()
    dest = HOME / 'releases' / label
    require(not dest.exists(), '相同版本已存在。请核对 current 指向，禁止覆盖旧版本。')
    root = Path(tempfile.mkdtemp(dir=dest.parent))
    shutil.copytree(HERE / 'release', root, dirs_exist_ok=True)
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


def offline_init(source):
    require(sys.stdin.isatty(), '请在本人控制的交互终端运行初始设置，禁止通过聊天传递密码')
    password = getpass.getpass('A001 管理员新密码（12–64 位）: ')
    require(12 <= len(password) <= 64 and password.strip() == password and
            password == getpass.getpass('再次输入: '), '口令不一致或长度不符')
    # 在建立正式目录前验证并准备数据库。错误口令、错误源库均可直接重试。
    with tempfile.TemporaryDirectory(dir=STATE.parent) as tmp:
        work = Path(tmp)
        with ZipFile(HERE / 'release/tomcat/webapps/student-registration.war') as z:
            z.extractall(work)
        shutil.copyfile(HERE / 'tools/CloudInit.class', work / 'CloudInit.class')
        arguments = ['.']
        if source:
            shutil.copyfile(source, work / 'input.mv.db')
            arguments.append('input.mv.db')
        for p in [work, *work.rglob('*')]:
            shutil.chown(p, USER, USER)
        cp = '.:WEB-INF/classes:WEB-INF/lib/*:/opt/tomcat9/lib/servlet-api.jar'
        subprocess.run(['runuser','-u',USER,'--',JAVA,'-Dfile.encoding=UTF-8','-cp',cp,'CloudInit',*arguments],
                       check=True, cwd=work, input=(password+'\n').encode())
        STATE.mkdir()
        DB.parent.mkdir(mode=0o700)
        shutil.chown(DB.parent, USER, USER)
        with (work/DB.name).open('rb') as src, DB.open('xb') as dest:
            shutil.copyfileobj(src, dest)
        DB.chmod(0o600)
        shutil.chown(DB, USER, USER)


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


def first(source):
    require(not HOME.exists() and not STATE.exists() and not UNIT.exists() and not CONFIG.exists()
            and not LOGS.exists(), '已有项目目录或服务，拒绝重新初始化。升级请用 update。')
    require(sys.stdin.isatty(), '请由本人在服务器交互终端进行首次初始化')
    if source:
        require(source.is_file() and source.name.endswith('.mv.db'), '请选择离线 v5 数据库副本')
    with socket.socket() as s:
        s.bind(('127.0.0.1',8080))
    offline_init(source)
    (HOME / 'releases').mkdir(parents=True)
    CONFIG.mkdir()
    LOGS.mkdir(mode=0o700)
    shutil.chown(LOGS, USER, USER)
    dest = install_release()
    (CONFIG/'origin').write_text('ORIGIN='+STAGE_ORIGIN+'\n')
    shutil.copyfile(HERE/'site.caddy', CONFIG/'site.caddy')
    shutil.copyfile(HERE/SERVICE, UNIT)
    link(dest, LIVE)
    ctl('daemon-reload')
    ctl('enable','--now',SERVICE)
    require(health(version(dest)), '请核对 journalctl -u student-registration，勿反复初始化')


def switch(rollback):
    require(LIVE.is_symlink() and DB.is_file(), '未找到现有服务或数据库')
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
    backups = STATE/'backups'
    backups.mkdir(mode=0o700, exist_ok=True)
    backup = backups/(version(old)+'-'+str(time.time_ns()))
    backup.mkdir(mode=0o700)
    ctl('stop',SERVICE)
    try:
        # H2 正常关闭后备份，日志始终放在版本目录之外。
        shutil.copy2(DB, backup/DB.name)
        print('DATABASE BACKUP', backup, flush=True)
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
    parser.add_argument('--from-copy', type=Path)
    args = parser.parse_args()
    label = verify()
    print('VERIFIED',label,flush=True)
    if args.action == 'verify':
        return
    require(os.geteuid()==0,'需要由服务器管理员执行')
    require(args.action == 'install' or not args.from_copy,'仅首次部署可以导入副本')
    require(JAVA.is_file() and all((TC/file).is_file() for file in (
        'lib/servlet-api.jar','bin/bootstrap.jar','bin/tomcat-juli.jar','conf/web.xml',
        'conf/context.xml','conf/catalina.properties')),'请先安装 Java 17 并准备 /opt/tomcat9')
    info = subprocess.check_output([JAVA,'-cp',TC/'lib/catalina.jar','org.apache.catalina.util.ServerInfo'], text=True)
    require('Apache Tomcat/9.' in info, '当前 WAR 使用 javax.servlet，请提供 Tomcat 9')
    require(pwd.getpwnam(USER).pw_uid != 0, '必须使用非 root 服务用户')
    os.umask(0o022)
    with open('/run/student-registration-release.lock','a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if args.action == 'install':
            first(args.from_copy)
        else:
            switch(args.action == 'rollback')


if __name__ == '__main__':
    main()
