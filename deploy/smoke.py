"""对压缩包中的实际 WAR 做隔离测试，只在新临时目录建库。可选参数为测试生成的 v5 库。"""
from pathlib import Path
import argparse, contextlib, hashlib, json, os, shutil, socket, subprocess, sys, tarfile, tempfile, time
import urllib.request, urllib.error
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tests'))
import test_rest_http as api

# 仅用于每次全新、回环地址的临时测试实例。
PASS = 'Local-QA-Only-2026'
JAVA = ['java','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','-Dstderr.encoding=UTF-8']
api.ORIGIN = 'https://xk.example.test'


def port():
    with socket.socket() as s:
        s.bind(('127.0.0.1',0))
        return s.getsockname()[1]


def account(name, password=PASS):
    c = api.Client()
    status, data, h = c.call('POST','/session',{'username':name,'password':password})
    assert status == 201, (status, data)
    c.csrf = data['csrfToken']
    return c


def test(args):
    root = ROOT.parent/'.artifacts/cloud-smoke'
    root.mkdir(parents=True,exist_ok=True)
    temp = Path(tempfile.mkdtemp(dir=root))
    print('STAGE',temp,flush=True)
    with tarfile.open(args.package) as archive:
        for entry in archive.getnames():
            assert not entry.endswith(('.db','.log','.zip','.key','.pem','.env','.txt.bak','.args'))
        archive.extractall(temp,filter='data')
    pkg = temp / 'student-registration'
    release = pkg/'release'
    web = release/'web'
    label = (web/'release.txt').read_text().strip()
    for row in (pkg/'SHA256SUMS').read_text().splitlines():
        sha, item = row.split('  ',1)
        assert hashlib.sha256((pkg/item).read_bytes()).hexdigest() == sha
    for name in ('index.html','app.js','config.js'):
        s = (web/name).read_text('utf-8')
        assert not any(p in s for p in ('data-pass=', '123456','127.0.0.1:18280','localhost:'))
    assert 'apiBase:\'/student-registration/api\'' in (web/'config.js').read_text()
    tc = args.tomcat.absolute()
    base = release / 'tomcat'
    with ZipFile(base/'webapps/student-registration.war') as z:
        z.extractall(temp/'offline')
        assert z.read('WEB-INF/classes/release.txt').decode().strip()==label
        for f in z.namelist():
            if f.endswith('.class'):
                assert int.from_bytes(z.read(f)[6:8],'big') == 61
            if f.endswith('.sql'):
                assert b'120000:' not in z.read(f)
    print('PASS archive integrity, no demo credentials in web or SQL, Java 17 class files')
    cp = os.pathsep.join(['student-registration/tools','offline/WEB-INF/classes','offline/WEB-INF/lib/*',
                          str(tc/'lib/servlet-api.jar')])
    def init(folder,fixture=None):
        (temp/folder).mkdir()
        cmd = JAVA+['-cp',cp,'CloudInit',folder]
        if fixture:
            shutil.copyfile(fixture,temp/'classroom.mv.db')
            cmd += ['classroom.mv.db']
        subprocess.run(cmd,cwd=temp,input=(PASS+'\n').encode(),check=True)
        second = subprocess.run(cmd,cwd=temp,input=(PASS+'\n').encode(),capture_output=True)
        assert second.returncode != 0 and '目标文件已存在' in second.stderr.decode()
    init('fresh')
    if args.fixture:
        init('imported',args.fixture)
        def enrollment_digest(name):
            sql = 'SELECT id,student_id,course_id,created_at FROM enrollments ORDER BY id'
            cmd = JAVA+['-cp',cp,'org.h2.tools.Shell','-url','jdbc:h2:file:./'+name+';IFEXISTS=TRUE;ACCESS_MODE_DATA=r',
                        '-user','sa','-password','','-sql',sql]
            output = subprocess.check_output(cmd,cwd=temp).decode().strip().splitlines()
            assert len(output)>2 and 'STUDENT_ID' in output[0]
            return hashlib.sha256('\n'.join(output[:-1]).encode()).hexdigest()
        assert enrollment_digest('classroom') == enrollment_digest('imported/student-registration')
        print('PASS import unchanged enrollment IDs, owners, course IDs and timestamps')
    conf = base/'conf'
    for f in ('web.xml','context.xml','catalina.properties'):
        shutil.copyfile(tc/'conf'/f, conf/f)
    http, stop = port(),port()
    api.ORIGIN = 'http://127.0.0.1:'+str(http)
    api.BASE = api.ORIGIN+'/student-registration/api'
    # 测试机没有 Caddy 时，使用单独的 ROOT 测试上下文提供同源静态文件。
    if args.browser:
        shutil.copytree(web,base/'webapps/ROOT')
    config = conf / 'server.xml'
    xml = config.read_text().replace('port="8080"', f'port="{http}"').replace(
        '<Server port="-1">', f'<Server port="{stop}" shutdown="STOP-TEST">')
    config.write_text(xml,encoding='utf8')
    (temp/'run').mkdir()
    (base/'logs').mkdir()
    ops = temp/'ops/operation.log'
    @contextlib.contextmanager
    def server(folder):
        command = JAVA+[f'-Dcatalina.home={tc}', f'-Dcatalina.base={base}',f'-Djava.io.tmpdir={temp/"run"}',
            f'-Dstudent.database={temp/folder/"student-registration"}',f'-Dstudent.logDir={temp/"ops"}',
            '-Dstudent.origins='+api.ORIGIN,'-cp',os.pathsep.join(str(tc/'bin'/f) for f in ('bootstrap.jar','tomcat-juli.jar')),
            'org.apache.catalina.startup.Bootstrap','start']
        with (temp/'tomcat.log').open('ab') as out:
            child = subprocess.Popen(command,cwd=temp,stdout=out,stderr=out)
            try:
                for i in range(110):
                    if child.poll() is not None: break
                    try:
                        with urllib.request.urlopen(api.BASE+'/health',timeout=2) as response:
                            reply = json.load(response)
                            if reply['release']==label and reply['storage']=='database': break
                    except (OSError,ValueError):
                        pass
                    time.sleep(.2)
                else:
                    raise RuntimeError('Tomcat failed to deploy. See '+str(temp/'tomcat.log'))
                assert child.poll() is None
                yield
            finally:
                if child.poll() is None:
                    try:
                        with socket.create_connection(('127.0.0.1',stop),timeout=2) as s:
                            s.sendall(b'STOP-TEST')
                        child.wait(15)
                    except (OSError,subprocess.TimeoutExpired):
                        child.terminate()
                        child.wait(10)
    def reject_demo():
        for who in ('admin','teacher01','student01'):
            assert api.Client().call('POST','/session',{'username':who,'password':'123456'})[0] == 401
    with server('fresh'):
        reject_demo()
        guest=api.Client()
        assert guest.call('GET','/courses')[0]==401
        assert guest.call('GET','/public/portal')[0]==200
        assert guest.call('GET','/public/portal',headers={'Origin':'https://invalid.example'})[0]==403
        status, _, headers=guest.call('POST','/session',{'username':'admin','password':PASS},
                            headers={'X-Forwarded-For':'203.0.113.18','X-Forwarded-Proto':'https'})
        assert status==201 and 'Secure' in headers.get('Set-Cookie') and 'HttpOnly' in headers.get('Set-Cookie')
        admin=account('A001')
        user = dict(id='S900',name='云端验证',username='cloudtest',department='软件学院',grade=2024,major='软件工程',role='STUDENT')
        status,body,_=admin.call('POST','/admin/user-imports',{'rows':[user,dict(user,password='123456'),dict(user,password=PASS)]})
        assert status==200 and body.get('created')==1 and body.get('skipped')==2,body
        print('PASS 401 demo/guest, 403 invalid Origin, Secure cookie, import rejects absent/short passwords')
        term=admin.call('GET','/admin/term')[1]
        term.pop('id')
        day,now=86400000,int(time.time()*1000)
        term.update(selectionStart=now-5*day,selectionEnd=now+9*day)
        assert admin.call('PUT','/admin/term',term)[0]==200
        for b in admin.call('GET','/admin/batches')[1]['items']:
            assert admin.call('DELETE','/admin/batches/'+b['id'])[0]==204
        b.update(name='验收批次',targetGrade=2024,startTime=now-day,endTime=now+day)
        b.pop('id')
        assert admin.call('POST','/admin/batches',b)[0]==201
        stu=account('cloudtest')
        courses=stu.call('GET','/courses')[1]['items']
        assert len(courses)==69
        status,record,_=stu.call('POST','/enrollments',{'courseId':'C002'})
        assert status==201,record
        assert stu.call('POST','/enrollments',{'courseId':'C002'})[0]==409
        assert stu.call('DELETE','/session')[0]==204
        print('PASS 69 classes, GET 200, POST C002 201, duplicate 409, logout 204')
        if args.browser:
            subprocess.run(['node',ROOT/'deploy/web-smoke.cjs',api.ORIGIN],check=True)
    old_log=ops.read_bytes()
    assert b'203.0.113.18' in old_log and b'C002' in old_log and PASS.encode() not in old_log
    with server('fresh'):
        row=account('cloudtest').call('GET','/enrollments/'+record['id'])[1]
        assert row['course']['id']=='C002'
    assert ops.read_bytes().startswith(old_log) and len(ops.read_bytes())>len(old_log)
    print('PASS actual WAR restart: same enrollment, append-only log, forwarded IP')
    if args.fixture:
        with server('imported'):
            reject_demo()
            account('A001')
        print('PASS imported v5 rejects classroom credentials and accepts new administrator')
    print('CLOUD WAR CHECKS PASSED',label)


if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('package',type=Path)
    ap.add_argument('--tomcat',type=Path,default=os.getenv('CATALINA_HOME','D:/software/Tomcat/apache-tomcat-9.0.123'))
    ap.add_argument('--fixture',type=Path)
    ap.add_argument('--browser',action='store_true')
    test(ap.parse_args())
