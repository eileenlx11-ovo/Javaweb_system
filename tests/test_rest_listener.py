"""在测试 Tomcat 上核对课堂演示、过滤规则、用户归属、文件及管理员记录。"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import os
from urllib.parse import quote
import unittest
from xml.etree import ElementTree

from test_rest_http import BASE, Client

ROOT = Path(__file__).resolve().parents[1]
DEMO = BASE == 'http://127.0.0.1:18480/student-registration/api'
LOG = Path(os.environ.get('COURSE_LOG_DIR', ROOT / '.artifacts/rest-test/runtime/logs')) / 'operation.log'


def lines():
    return LOG.read_text(encoding='utf-8').splitlines() if LOG.is_file() else []


class ListenerRegistration(unittest.TestCase):
    def test_registered_in_tomcat(self):
        xml = ElementTree.parse(ROOT / 'src/main/webapp/WEB-INF/web.xml')
        self.assertIn('edu.demo.controller.OperationLogListener',
                      [e.text for e in xml.findall('.//{*}listener-class')],
                      '需要在 web.xml 注册请求监听器，仅有数据库监听器不能记录每次请求。')


@unittest.skipUnless(DEMO or BASE == 'http://127.0.0.1:18082/student-registration/api',
                     '使用 scripts/test-rest.ps1 创建隔离库')
class RequestLogTest(unittest.TestCase):
    def setUp(self):
        self.admin = Client()
        self.admin.login('admin')
        self.client = Client()

    def records(self):
        status, data, _ = self.admin.call('GET', '/admin/logs?limit=100')
        self.assertEqual(status, 200)
        return data['items']

    def test_four_classroom_actions(self):
        if not DEMO:
            self.client.login()
            self.assertEqual(self.client.clear()[0], 204)
        student = Client()
        first_id = self.records()[0]['id']
        offset = len(lines())
        self.assertEqual(student.call('GET', '/courses')[0], 401)
        student.login('student01')
        search = '/courses?q=C002&state=all'
        status, results, _ = student.call('GET', search)
        self.assertEqual((status, results['items'][0]['id']), (200, 'C002'))
        self.assertEqual(student.call('POST', '/enrollments', {'courseId':'C002'})[0], 201)

        rows = [r for r in reversed(self.records()) if r['id'] > first_id]
        expected = [('ANONYMOUS', 'GET', '/api/courses', 401),
                    ('S001', 'POST', '/api/session', 201),
                    ('S001', 'GET', '/api' + search, 200),
                    ('S001', 'POST', '/api/enrollments', 201)]
        self.assertEqual([(r['operatorId'], r['httpMethod'], r['requestUri'], r['statusCode'])
                          for r in rows], expected, '管理员日志要包含成功查课，每个操作只记一次')
        actual = lines()[offset:]
        self.assertEqual(len(actual), len(expected), '请在请求结束时将每次业务操作追加为一行')
        for line, row in zip(actual, rows):
            self.assertRegex(line, r'^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}')
            self.assertGreater(row['createdAt'], 0)
            self.assertGreaterEqual(row['durationMs'], 0)
            self.assertEqual(row['clientIp'], '127.0.0.1')
            for value in (row['operatorName'], row['action'], row['clientIp'], row['httpMethod'],
                          row['requestUri'], str(row['statusCode']), str(row['durationMs'])+'ms'):
                self.assertIn(value, line)
        self.assertIn('未登录', actual[0])
        self.assertIn('用户登录', actual[1])
        self.assertIn('查询课程', actual[2])
        self.assertIn('选修课程 C002', actual[3])
        if DEMO:
            print('\n本次操作记录（北京时间）')
            for row in actual:
                print(row)
            print(f'\n演示日志文件  {LOG}')
            return
        self.assertEqual(student.call('GET', '/enrollments')[0], 200)
        self.assertIn('查询已选课程', lines()[-1])
        self.assertEqual(student.call('DELETE', '/session')[0], 204)
        self.assertIn('S001', lines()[-1])
        self.assertIn('204', lines()[-1])
        print('PASS classroom: guest 401, login 201, courses 200, enrollment 201, list 200, logout 204')

    def test_ignore_noise_and_protect_credentials(self):
        failed = {'username':'student01', 'password':'not-a-real-password'}
        offset = len(lines())
        self.assertEqual(self.client.call('POST','/session', failed)[0], 401)
        self.client.login(remember=True)
        q = quote('数据库')
        self.assertEqual(self.client.call('GET','/courses?q='+q+'&token=hiddenToken&password=hiddenPwd',
                                         headers={'X-Forwarded-For':'192.0.2.1'})[0], 200)
        self.assertEqual(self.client.call('GET','/courses?q=foo%0D%0Abar%7Cbaz')[0], 200)
        self.assertEqual(self.client.call('GET','/admin/users')[0], 403)
        self.assertEqual(self.client.call('GET','/courses/not-found')[0], 404)
        visible = self.records()[:6]
        actual = lines()[offset:]
        self.assertEqual(len(actual), 6)
        self.assertIn('登录失败', actual[0])
        self.assertIn('未登录', actual[0])
        self.assertIn('数据库', actual[2])
        self.assertIn('S001', actual[4])
        self.assertIn('403', actual[4])
        self.assertIn('404', actual[5])
        captured = '\n'.join(actual) + str(visible)
        for value in ['not-a-real-password', 'hiddenToken', 'hiddenPwd', '192.0.2.1',
                      self.client.csrf, *(cookie.value for cookie in self.client.jar)]:
            self.assertNotIn(value, captured)
        before = lines()
        for verb, path in [('GET','/health'),('GET','/public/portal'),('GET','/session'),
                           ('GET','/notifications'),('HEAD','/courses'),('OPTIONS','/courses'),
                           ('GET','/favicon.ico'),('GET','/assets/ui.css')]:
            self.client.call(verb,path)
        self.assertEqual(self.records()[:6], visible)
        self.assertEqual(lines(), before, '排除静态资源、探活、预检、后台轮询和日志页面自身的查询')

    def test_parallel_requests_have_independent_actors(self):
        clients = [Client(), Client()]
        clients[0].login('student01')
        clients[1].login('student02')
        start = len(lines())
        def search(i):
            return clients[i % 2].call('GET', f'/courses?q=check{i:02d}')[0]
        with ThreadPoolExecutor(max_workers=6) as pool:
            self.assertEqual(list(pool.map(search, range(12))), [200]*12)
        actual = lines()[start:]
        self.assertEqual(len(actual), 12)
        for i in range(12):
            matches = [line for line in actual if f'q=check{i:02d}' in line]
            self.assertEqual(len(matches), 1)
            self.assertIn('S001' if i % 2 == 0 else 'S002', matches[0])
