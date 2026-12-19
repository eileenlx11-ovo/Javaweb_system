"""REST 行为契约；只在隔离测试实例运行，不清空用户数据库。"""
import concurrent.futures
import http.cookiejar
import json
import os
import unittest
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get('REST_TEST_URL', 'http://localhost:18082/student-registration/api')
ORIGIN = BASE.split('/student-registration/')[0]

class Client:
    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.csrf = None

    def call(self, method, path, body=None, headers=None, raw=None):
        h = {'Origin': ORIGIN, 'Accept':'application/json'}
        if self.csrf: h['X-CSRF-Token'] = self.csrf
        if body is not None:
            raw = json.dumps(body).encode()
            h['Content-Type'] = 'application/json'
        h.update(headers or {})
        req = urllib.request.Request(BASE + path, data=raw, headers=h, method=method)
        try: response = self.opener.open(req, timeout=15)
        except urllib.error.HTTPError as error: response = error
        data = response.read()
        parsed = json.loads(data) if data else None
        return response.status, parsed, response.headers

    def login(self, username='student01', remember=False):
        status, data, h = self.call('POST', '/session', {'username':username, 'password':'123456', 'remember':remember})
        assert status == 201, (status, data)
        self.csrf = data['csrfToken']
        return data, h

    def clear(self):
        _, _, headers = self.call('GET', '/enrollments')
        return self.call('DELETE', '/enrollments', headers={'If-Match':headers['ETag']})

class ApiIndexTest(unittest.TestCase):
    def test_links_use_application_context(self):
        root = urllib.parse.urlsplit(BASE).path.rstrip('/')
        paths = {'portal': '/public/portal', 'health': '/health', 'session': '/session',
                 'courses': '/courses', 'enrollments': '/enrollments'}
        for suffix in ('', '/'):
            with self.subTest(suffix=suffix):
                status, data, _ = Client().call('GET', suffix)
                self.assertEqual(status, 200)
                self.assertEqual(data['links'], {key: root + path for key, path in paths.items()})


class RestTest(unittest.TestCase):
    def setUp(self):
        self.c = Client()
        self.c.login()
        self.assertEqual(self.c.clear()[0], 204)

    def add(self, course, client=None):
        return (client or self.c).call('POST', '/enrollments', {'courseId':course})

    def test_session_has_one_identity_for_all_roles(self):
        for username in ('admin', 'teacher01', 'student01'):
            client = Client()
            session, _ = client.login(username, remember=True)
            for identity in (session, client.call('GET', '/session')[1]):
                self.assertEqual(set(identity), {'user','csrfToken','expiresAt'})
                self.assertEqual(identity['user']['username'], username)

    def test_json_catalog_and_search(self):
        status, data, h = self.c.call('GET', '/courses')
        self.assertEqual(status, 200)
        self.assertIn('application/json', h['Content-Type'])
        self.assertEqual(len(data['items']), sum(c['classCount'] for c in data['categories']))
        self.assertTrue({'C001','C002','C019'} <= {c['id'] for c in data['items']})
        self.assertEqual(data['term']['creditLimit'], 18)
        self.assertEqual(self.c.call('GET', '/courses?q=Java')[1]['items'][0]['id'], 'C001')
        self.assertEqual(self.c.call('GET', '/courses?q=O%27Reilly')[1]['items'], [])
        self.assertEqual(self.c.call('GET', '/courses/C001')[1]['name'], 'Java Web应用开发')

    def test_creation_location_query_and_delete(self):
        status, item, h = self.add('C001')
        self.assertEqual(status, 201)
        self.assertTrue(h['Location'].endswith('/enrollments/' + item['id']))
        self.assertEqual(self.c.call('GET', '/enrollments/' + item['id'])[1]['course']['id'], 'C001')
        _, data, h = self.c.call('GET', '/enrollments')
        self.assertEqual((data['summary']['count'],data['summary']['credits']), (1,3))
        self.assertEqual(self.c.call('DELETE', '/enrollments/' + item['id'], headers={'If-Match':h['ETag']})[:2], (204,None))
        self.assertEqual(self.c.call('GET', '/enrollments/' + item['id'])[0], 404)

    def test_conflicts_and_limit_are_transactional(self):
        self.assertEqual(self.add('C001')[0], 201)
        self.assertEqual(self.add('C001')[0], 409)
        self.assertEqual(self.add('C006')[0], 409)
        for course in ['C002','C003','C008']: self.assertEqual(self.add(course)[0], 201)
        self.assertEqual(self.add('C019')[0], 409)
        _, data, _ = self.c.call('GET', '/enrollments')
        self.assertEqual(data['summary']['credits'], 14)
        self.assertEqual(len(data['items']), 4)

    def test_replace_keeps_id_and_failed_replace_keeps_old(self):
        _, one, _ = self.add('C001')
        _, two, _ = self.add('C002')
        _, _, h = self.c.call('GET', '/enrollments')
        self.assertEqual(self.c.call('PUT', '/enrollments/' + two['id'], {'courseId':'C006'}, {'If-Match':h['ETag']})[0], 409)
        self.assertEqual(self.c.call('GET', '/enrollments/' + two['id'])[1]['course']['id'], 'C002')
        status, changed, _ = self.c.call('PUT', '/enrollments/' + one['id'], {'courseId':'C006'}, {'If-Match':h['ETag']})
        self.assertEqual(status, 200)
        self.assertEqual((changed['id'], changed['course']['id']), (one['id'], 'C006'))
        self.assertEqual(changed['createdAt'], one['createdAt'])
        self.assertEqual(self.c.call('GET', '/enrollments/' + one['id'])[1], changed)

    def test_stale_and_missing_preconditions(self):
        _, _, h = self.c.call('GET', '/enrollments')
        self.add('C001')
        self.assertEqual(self.c.call('DELETE', '/enrollments')[0], 428)
        self.assertEqual(self.c.call('DELETE', '/enrollments', headers={'If-Match':h['ETag']})[0], 412)
        self.assertEqual(self.c.call('GET', '/enrollments')[1]['summary']['count'], 1)

    def test_students_are_isolated_and_client_cannot_spoof(self):
        _, item, _ = self.add('C001')
        other = Client(); other.login('student03')
        self.assertNotIn(item['id'], [x['id'] for x in other.call('GET', '/enrollments')[1]['items']])
        self.assertEqual(other.call('GET', '/enrollments/' + item['id'])[0], 404)
        self.assertEqual(other.call('POST','/enrollments',{'courseId':'C002','studentId':'S001'})[0],400)

    def test_anonymous_and_wrong_credentials_have_401(self):
        client = Client()
        for method, path, body in [('GET','/courses',None),('GET','/enrollments',None),('POST','/enrollments',{'courseId':'C001'})]:
            self.assertEqual(client.call(method,path,body)[0], 401)
        self.assertEqual(client.call('POST','/session',{'username':'admin','password':'bad'})[0],401)

    def test_failed_password_login_revokes_previous_session_and_remember_token(self):
        for failure, expected in [({'username':'student01','password':'bad'},401), ({},400)]:
            client = Client()
            client.login(remember=True)
            saved = list(client.jar)
            self.assertEqual(client.call('POST','/session',failure)[0], expected)
            self.assertFalse(list(client.jar))
            replay = Client()
            for cookie in saved:
                replay.jar.set_cookie(cookie)
            self.assertEqual(replay.call('GET','/session')[0],401)
            self.assertEqual(replay.call('POST','/session',{'source':'cookie'})[0],401)

    def test_all_teacher_course_operations_are_scoped(self):
        teacher = Client()
        teacher.login('teacher01')
        for method, path, body in [
            ('GET','/teacher/courses/C002/students',None),
            ('PUT','/teacher/courses/C002/teaching-info',{}),
            ('POST','/teacher/courses/C002/announcements',{'title':'test','content':'test'}),
            ('POST','/teacher/capacity-requests',{'courseId':'C002','requestedCapacity':70,'reason':'test'})
        ]:
            status, data, _ = teacher.call(method,path,body)
            self.assertEqual((status,data['error']['code']), (403,'data_ownership_forbidden'))

    def test_logout_revokes_cookie_and_server_token(self):
        client = Client(); _, h = client.login(remember=True)
        saved = list(client.jar)
        self.assertTrue(any('HttpOnly' in x and 'Max-Age=604800' in x for x in h.get_all('Set-Cookie')))
        self.assertEqual(client.call('DELETE','/session')[0],204)
        replay=Client()
        for cookie in saved: replay.jar.set_cookie(cookie)
        self.assertEqual(replay.call('GET','/session')[0],401)
        self.assertEqual(replay.call('POST','/session',{'source':'cookie'})[0],401)

    def test_cookie_restore_is_post_and_query_does_not_restore(self):
        client=Client(); client.login(remember=True)
        for c in list(client.jar):
            if c.name=='STUDENT_SESSION': client.jar.clear(c.domain,c.path,c.name)
        status,_,h=client.call('GET','/session')
        self.assertEqual(status,401)
        self.assertIsNone(h.get('Set-Cookie'))
        status,data,h=client.call('POST','/session',{'source':'cookie'})
        self.assertEqual(status,201)
        self.assertEqual(data['user']['id'],'S001')
        self.assertEqual(set(data), {'user','csrfToken','expiresAt'})

    def test_method_resource_status_and_json_errors(self):
        for method,path,body,expected in [('POST','/courses',{},405),('PUT','/session',{},405),('GET','/login',None,404),('GET','/courses/xxx',None,404),('POST','/enrollments',{},400),('POST','/enrollments',{'courseId':'xxx'},404)]:
            status,data,h=self.c.call(method,path,body)
            self.assertEqual(status,expected,(method,path,data))
            self.assertEqual(data['error']['status'],expected)
            self.assertIn('application/json',h['Content-Type'])
            if expected==405: self.assertIn('GET',h['Allow'])

    def test_json_validation_and_origin_csrf(self):
        self.assertEqual(self.c.call('POST','/enrollments',raw=b'courseId=C001',headers={'Content-Type':'text/plain'})[0],415)
        self.assertEqual(self.c.call('POST','/enrollments',raw=b'{',headers={'Content-Type':'application/json'})[0],400)
        self.assertEqual(self.c.call('POST','/enrollments',raw=b'{"courseId":"C001","courseId":"C002"}',headers={'Content-Type':'application/json'})[0],400)
        self.assertEqual(self.c.call('POST','/enrollments',{'courseId':'C001'},headers={'X-CSRF-Token':'bad'})[0],403)
        self.assertEqual(self.c.call('POST','/enrollments',{'courseId':'C001'},headers={'Origin':'https://untrusted.example'})[0],403)
        self.assertEqual(self.c.call('GET','/courses?state=unknown')[0],400)

    def test_preflight_allows_same_origin(self):
        status,body,h=Client().call('OPTIONS','/enrollments',headers={'Access-Control-Request-Method':'DELETE','Access-Control-Request-Headers':'x-csrf-token,if-match'})
        self.assertEqual((status,body),(204,None))
        self.assertEqual(h['Access-Control-Allow-Origin'],ORIGIN)
        self.assertEqual(h['Access-Control-Allow-Credentials'],'true')
        self.assertIn('DELETE',h['Access-Control-Allow-Methods'])

    def test_queries_have_no_selection_side_effects(self):
        _, item, _ = self.add('C001')
        _,before,h=self.c.call('GET','/enrollments')
        for path in ['/courses','/courses?state=available','/courses?replacement='+item['id'],'/enrollments','/session']:
            self.assertEqual(self.c.call('GET',path)[0],200)
        _,after,h2=self.c.call('GET','/enrollments')
        self.assertEqual(before,after)
        self.assertEqual(h['ETag'],h2['ETag'])

    def test_single_enrollment_etag_matches_body_under_concurrency(self):
        _,item,_=self.add('C001')
        path='/enrollments/'+item['id']
        base=int(self.c.call('GET',path)[2]['ETag'].strip('"'))
        writer=Client(); writer.login()
        reader=Client(); reader.login()
        def updates():
            for index in range(24):
                _,_,headers=writer.call('GET','/enrollments')
                course='C006' if index%2==0 else 'C001'
                self.assertEqual(writer.call('PUT',path,{'courseId':course},{'If-Match':headers['ETag']})[0],200)
        def reads():
            for _ in range(48):
                status,item,headers=reader.call('GET',path)
                self.assertEqual(status,200)
                revision=int(headers['ETag'].strip('"'))-base
                self.assertEqual(item['course']['id'],'C006' if revision%2 else 'C001')
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            futures=[pool.submit(updates),pool.submit(reads)]
            for future in futures: future.result()

    def test_concurrent_connections_obey_credit_limit(self):
        clients=[Client() for _ in range(5)]
        for c in clients: c.login()
        with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
            statuses=list(pool.map(lambda pair: self.add(pair[1],pair[0])[0],zip(clients,['C001','C002','C003','C008','C019'])))
        self.assertEqual(statuses.count(201),4)
        self.assertEqual(statuses.count(409),1)
        _,data,_=self.c.call('GET','/enrollments')
        self.assertLessEqual(data['summary']['credits'],18)
        self.assertEqual(data['summary']['count'],4)

if __name__ == '__main__': unittest.main()
