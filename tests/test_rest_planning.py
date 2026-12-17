"""预选允许时间冲突，课程组和正式选课约束由服务器统一检查。"""
import concurrent.futures
import unittest
import uuid
from test_rest_http import Client


class PlanningTest(unittest.TestCase):
    def setUp(self):
        self.admin = Client()
        self.admin.login('admin')

    def account(self, grade=2025):
        sid = 'U' + uuid.uuid4().hex[:10]
        status, _, _ = self.admin.call('POST', '/admin/users', {
            'id': sid, 'username': sid, 'role': 'STUDENT', 'name': '预排测试',
            'grade': grade, 'major': '软件工程', 'password': '123456'})
        self.assertEqual(status, 201)
        client = Client()
        client.login(sid)
        return client, sid

    def draft(self, client, cid, **options):
        return client.call('POST', '/favorites', {'courseId': cid, 'inPlan': True, **options})[:2]

    def planned(self, client):
        result = client.call('GET', '/enrollments')[1]['draftCourses']
        return sorted(c['id'] for c in result)

    def test_parallel_draft_confirmed_switch_and_reminder(self):
        client, _ = self.account()
        self.assertEqual(self.draft(client, 'C001', watchSeat=True)[0], 201)
        status, body = self.draft(client, 'C009')
        self.assertEqual(status, 409)
        self.assertIn('C001', body['error']['message'])
        self.assertEqual(self.draft(client, 'C009', previousCourseId='C002')[0], 409)
        self.assertEqual(self.planned(client), ['C001'])
        self.assertEqual(self.draft(client, 'C009', previousCourseId='C001')[0], 201)
        self.assertEqual(self.planned(client), ['C009'])
        self.assertEqual(self.draft(client, 'C001', previousCourseId='C001')[0], 409)
        self.assertEqual(client.call('POST','/favorites',{'courseId':'C009','watchSeat':True})[0], 200)
        saved = {c['id']: c for c in client.call('GET','/courses?state=favorite')[1]['items']}
        self.assertTrue(saved['C001']['watchSeat'] and not saved['C001']['inPlan'])
        self.assertTrue(saved['C009']['inPlan'] and saved['C009']['watchSeat'])

    def test_parallel_drafts_cannot_race(self):
        client, sid = self.account()
        other = Client()
        other.login(sid)
        with concurrent.futures.ThreadPoolExecutor(2) as pool:
            writes = [pool.submit(self.draft, client, 'C001'), pool.submit(self.draft, other, 'C009')]
            self.assertEqual(sorted(task.result()[0] for task in writes), [201, 409])
        self.assertEqual(len(self.planned(client)), 1)
        independent, _ = self.account()
        self.assertEqual(self.draft(independent, 'C001')[0], 201)

    def test_different_subject_overlap_allowed_until_commit(self):
        client, _ = self.account(2024)
        for cid in ('C001','C017'):
            self.assertEqual(self.draft(client,cid)[0], 201)
        self.assertEqual(self.planned(client), ['C001','C017'])
        self.assertEqual(client.call('POST','/enrollments',{'courseId':'C001'})[0], 201)
        self.assertEqual(self.planned(client), ['C017'])
        self.assertEqual(self.draft(client, 'C009')[0], 409)
        for cid in ('C009','C017'):
            self.assertEqual(client.call('POST','/enrollments',{'courseId':cid})[0], 409)
        _, data, headers = client.call('GET','/enrollments')
        enrolled = data['items'][0]['id']
        self.assertEqual(client.call('PUT','/enrollments/'+enrolled,{'courseId':'C009'},
                                     headers={'If-Match':headers['ETag']})[0], 200)
        self.assertEqual(self.planned(client), ['C017'])
        self.assertEqual(client.call('POST','/enrollments',{'courseId':'C017'})[0], 201)
        self.assertEqual(self.planned(client), [])

    def test_administrator_assignment_reconciles_draft(self):
        client, sid = self.account()
        self.assertEqual(self.draft(client,'C009',watchSeat=True)[0],201)
        self.assertEqual(self.admin.call('POST','/admin/enrollments',{'studentId':sid,'courseId':'C001'})[0],201)
        self.assertEqual(self.planned(client), [])
        self.assertEqual(self.draft(client,'C001')[0],409)
        self.assertEqual(self.draft(client,'C009')[0],409)
        favorite = client.call('GET','/courses?state=favorite')[1]['items'][0]
        self.assertTrue(favorite['watchSeat'])
        self.assertFalse(favorite['inPlan'])


    def test_draft_and_formal_cannot_be_regrouped_as_parallel(self):
        client, sid = self.account(2024)
        self.assertEqual(self.draft(client,'C002')[0],201)
        self.assertEqual(client.call('POST','/enrollments',{'courseId':'C001'})[0],201)
        items = self.admin.call('GET','/admin/courses')[1]['items']
        course = next(c for c in items if c['id']=='C002')
        edit = {key:course[key] for key in ('name','teacherId','category','credits','capacity',
                'day','startPeriod','endPeriod','location','description')}
        edit['courseGroup'] = 'CS-WEB'
        code, body, _ = self.admin.call('PUT','/admin/courses/C002',edit)
        self.assertEqual((code, body.get('error',{}).get('code')),(409,'subject_conflict'))
        self.assertEqual(self.planned(client), ['C002'])
        self.assertEqual(client.call('GET','/enrollments')[1]['items'][0]['course']['id'],'C001')

    def test_enrollment_and_draft_from_separate_windows(self):
        client, sid = self.account(2024)
        other=Client()
        other.login(sid)
        with concurrent.futures.ThreadPoolExecutor(2) as pool:
            left=pool.submit(self.draft,client,'C009')
            right=pool.submit(other.call,'POST','/enrollments',{'courseId':'C001'})
            self.assertIn(left.result()[0],(201,409))
            self.assertEqual(right.result()[0],201)
        _, data, _ = client.call('GET','/enrollments')
        self.assertEqual([r['course']['id'] for r in data['items']],['C001'])
        self.assertEqual(data['draftCourses'],[])
