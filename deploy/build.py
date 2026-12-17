"""从本地课堂项目编译可上传的二进制包。构建只读源码，不打开日常数据库。"""
import argparse
import hashlib
import os
import re
import shutil
import subprocess
import tarfile
import tempfile
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

DEPLOY = Path(__file__).resolve().parent
ROOT = DEPLOY.parent
SRC = ROOT / 'backend/src/main'
FRONT = ROOT / 'frontend'
WORK = ROOT / '.artifacts/cloud'
UTF = 'utf-8'


def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def server_catalog(target):
    # 只提取课程、培养方案、学期和授课教师。样例学生、选课、通知与登录散列均不发布。
    source = SRC / 'resources/db'
    target.mkdir()
    for name in ('schema.sql', 'draft-upgrade.sql'):
        shutil.copyfile(source / name, target / name)

    def statements(name):
        raw = re.sub(r'(?m)^--.*$', '', (source / name).read_text(UTF))
        return [s.strip() for s in raw.split(';') if s.strip()]

    def without_passwords(s):
        value, count = re.subn(r"'120000:[A-Za-z0-9+/=]+:[A-Za-z0-9+/=]+'", "'!'", s)
        if not count or '120000:' in value:
            raise ValueError("请核对教师账号 SQL，禁止带入旧口令")
        return value

    main = statements('seed.sql')
    header, values = main[0].split('VALUES', 1)
    teachers = [s.rstrip(',') for s in values.splitlines() if "'TEACHER'" in s]
    if not teachers or 'INSERT INTO users' not in header:
        raise ValueError('未找到授课教师')
    init = [without_passwords(header + 'VALUES\n' + ',\n'.join(teachers))]
    init += [s for s in main if s.startswith(('INSERT INTO terms(', 'INSERT INTO courses(', 'INSERT INTO study_plans('))]
    more = []
    for s in statements('academic-demo.sql'):
        if s.startswith(('MERGE INTO study_plans', 'INSERT INTO study_module_rules', 'INSERT INTO courses ')):
            more.append(s)
        elif s.startswith('INSERT INTO users') and "'TEACHER'" in s:
            more.append(without_passwords(s))
    if len(init) != 4 or len(more) != 4:
        raise ValueError('课程目录结构变化，请核对云端白名单')
    # 课程生成脚本按 ACTIVE 教师关联。事务提交前统一禁用无密码的占位教师。
    more.append("UPDATE users SET status='DISABLED' WHERE role='TEACHER' AND password_hash='!'")
    for name, parts in [('seed.sql', init), ('academic-demo.sql', more)]:
        sql = ';\n'.join(parts) + ';\n'
        if any(s in sql for s in ['120000:', "'STUDENT'", "'ADMIN'", '123456']):
            raise ValueError('发现禁止打包的演示凭据或账号')
        (target / name).write_text(sql, UTF, newline='\n')


def build_web(web):
    (web / 'assets').mkdir(parents=True)
    (web / 'vendor').mkdir()
    for asset in ['vendor/attendance.ttf','vendor/Noto-OFL.txt','vendor/jspdf.umd.min.js',
                  'vendor/jsPDF-LICENSE.txt','app.js','attendance.js','timetable.js']:
        shutil.copyfile(FRONT / asset, web / asset)
    for css in ['styles.css','campus.css']:
        (web / css).write_text((FRONT / css).read_text(UTF).replace('campus.png','campus.webp'), UTF)
    html, count = re.subn(r'<details class="demo-accounts">.*?</details>', '',
                          (FRONT / 'index.html').read_text(UTF), flags=re.S)
    if count != 1 or 'data-pass=' in html or '123456' in html:
        raise ValueError('检查云端登录页演示账号')
    (web / 'index.html').write_text(html, UTF)
    (web / 'config.js').write_text("window.APP_CONFIG=Object.freeze({apiBase:'/student-registration/api',passwordMin:12});\n", UTF)
    subprocess.run(['node', DEPLOY/'encode.cjs', FRONT/'assets/campus.png', web/'assets/campus.webp'], check=True)
    for script in web.glob('*.js'):
        subprocess.run(['node','--check',script], check=True)


def build(tomcat, javac):
    WORK.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(dir=WORK))
    bundle = stage / 'student-registration'
    release = bundle / 'release'
    tools = bundle / 'tools'
    tools.mkdir(parents=True)
    web = release / 'web'
    build_web(web)
    app = stage / 'war'
    shutil.copytree(SRC / 'webapp', app)
    classes = app / 'WEB-INF/classes'
    classes.mkdir()
    servlet = tomcat / 'lib/servlet-api.jar'
    if not servlet.is_file():
        raise ValueError('请用 --tomcat 指定 Tomcat 9 的目录')
    # Windows 下 javac 启动器可能使用非中文代码页，工程内的参数使用相对路径。
    libs = sorted((app / 'WEB-INF/lib').glob('*.jar'))
    cp = os.pathsep.join([str(servlet.absolute()), *(str(p.relative_to(ROOT)) for p in libs)])
    opts = [javac,'-J-Dstderr.encoding=UTF-8','--release','17','-encoding','UTF-8','-classpath']
    sources = [p.relative_to(ROOT) for p in sorted((SRC/'java').rglob('*.java'))]
    subprocess.run(opts + [cp, '-d', classes.relative_to(ROOT), *sources], cwd=ROOT, check=True)
    subprocess.run(opts + [cp+os.pathsep+str(classes.relative_to(ROOT)),'-d',tools.relative_to(ROOT),
                           'deploy/CloudInit.java'], cwd=ROOT, check=True)
    server_catalog(classes/'db')
    (classes/'server-build').touch()
    server = release / 'tomcat'
    (server/'webapps').mkdir(parents=True)
    (server/'conf').mkdir()
    shutil.copyfile(DEPLOY/'server.xml',server/'conf/server.xml')
    for name in ['site.caddy','student-registration.service','release.py','README.md']:
        shutil.copyfile(DEPLOY/name, bundle/name)
    shutil.copyfile(ROOT/'THIRD-PARTY.md', bundle/'THIRD-PARTY.md')
    fingerprint = hashlib.sha256()
    for base in [bundle, app]:
        for p in sorted(base.rglob('*')):
            if p.is_file():
                fingerprint.update((p.relative_to(base).as_posix()+':'+digest(p)).encode())
    version = (FRONT/'release.txt').read_text(UTF).strip()+'-'+fingerprint.hexdigest()[:12]
    for dest in [web,classes]:
        (dest / 'release.txt').write_text(version+'\n',UTF)
    archive = server/'webapps/student-registration.war'
    with ZipFile(archive, 'w', ZIP_DEFLATED) as z:
        for p in sorted(app.rglob('*')):
            if p.is_file():
                z.write(p,p.relative_to(app).as_posix())
    manifest = ''.join(digest(p)+'  '+p.relative_to(bundle).as_posix()+'\n'
                       for p in sorted(bundle.rglob('*')) if p.is_file())
    (bundle/'SHA256SUMS').write_text(manifest,UTF,newline='\n')
    dest = ROOT/'dist'
    dest.mkdir(exist_ok=True)
    out = dest / (version+'-ubuntu.tar.gz')
    with tarfile.open(out, 'w:gz') as tar:
        tar.add(bundle, arcname='student-registration')
    print("PACKAGE",out)
    print("SHA256",digest(out))
    print("WEBP bytes", (web/'assets/campus.webp').stat().st_size)
    return out


if __name__ == '__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--tomcat', type=Path, default=os.getenv('CATALINA_HOME','D:/software/Tomcat/apache-tomcat-9.0.123'))
    parser.add_argument('--javac', default='javac')
    args=parser.parse_args()
    build(args.tomcat, args.javac)
