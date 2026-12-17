"""在测试 Tomcat 停止/重启两侧执行，验证真正的进程重启持久化。"""
import hashlib
import pathlib
import pickle
import sys
from test_rest_http import Client

path = pathlib.Path('.artifacts/rest-test/restart-state.bin')
log = path.parent / 'runtime/logs/operation.log'
if sys.argv[1] == 'prepare':
    client=Client(); client.login(remember=True); client.clear()
    status,item,_=client.call('POST','/enrollments',{'courseId':'C001'})
    assert status==201
    before = log.read_bytes()
    assert '选修课程 C001' in before.decode('utf-8').splitlines()[-1]
    path.write_bytes(pickle.dumps((list(client.jar),item['id'],len(before),hashlib.sha256(before).digest())))
    print('PREPARED persistent enrollment and remembered identity in isolated database')
elif sys.argv[1] == 'check':
    # 此文件仅由本测试写入，不加载外部 pickle。
    cookies,identity,old_size,old_digest=pickle.loads(path.read_bytes())
    client=Client()
    for cookie in cookies: client.jar.set_cookie(cookie)
    status,session,_=client.call('GET','/session')
    assert status==200 and session['user']['id']=='S001'
    status,enrollment,_=client.call('GET','/enrollments/'+identity)
    assert status==200 and enrollment['course']['id']=='C001'
    print('PASS actual Tomcat restart retains session and enrollment')
    for cookie in list(client.jar):
        if cookie.name=='STUDENT_SESSION': client.jar.clear(cookie.domain,cookie.path,cookie.name)
    assert client.call('GET','/session')[0]==401
    status,session,_=client.call('POST','/session',{'source':'cookie'})
    assert status==201 and session['user']['id']=='S001'
    print('PASS remember credential restores a new session after actual Tomcat restart')
    after = log.read_bytes()
    assert hashlib.sha256(after[:old_size]).digest() == old_digest, '重启不能改写既有日志'
    added = after[old_size:].decode('utf-8').splitlines()
    assert len(added)==2 and '查询已选课程' in added[0] and 'Cookie 恢复登录' in added[1], added
    assert all('S001' in line for line in added)
    print(f'PASS operation.log: {old_size} bytes preserved, {len(added)} new rows after actual Tomcat restart')
elif sys.argv[1] == 'legacy':
    for username, student, record, course in [('admin','S001','V1-ALPHA','C002'),('student02','S002','V1-BETA','C005')]:
        client=Client()
        session,_=client.login(username)
        assert (session['user']['role'],session['user']['id']) == ('STUDENT',student)
        status,items,_=client.call('GET','/enrollments')
        assert status==200 and [(row['id'],row['course']['id']) for row in items['items']]==[(record,course)]
    print('PASS Tomcat HTTP: both legacy accounts retain their own enrollment IDs and course IDs')
else:
    raise ValueError('使用 prepare、check 或 legacy')
