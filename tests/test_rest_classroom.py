"""从老师和学生的正常操作验证教务规则。数据在专用测试实例中。"""
import concurrent.futures
import unittest
from test_rest_http import Client


class ClassroomTest(unittest.TestCase):
    def setUp(self):
        self.admin = Client()
        self.admin.login('admin')
        self.student = Client()
        self.student.login()
        self.assertEqual(self.student.clear()[0], 204)

    def course(self, cid):
        status, data, _ = self.admin.call('GET', '/admin/courses')
        self.assertEqual(status, 200)
        course = next(c for c in data['items'] if c['id'] == cid)
        return {key: course[key] for key in ('name', 'teacherId', 'category', 'credits', 'capacity',
                'day', 'startPeriod', 'endPeriod', 'location', 'description')}

    def test_reschedule_rejects_conflict_and_allows_free_slot(self):
        for cid in ('C001', 'C002'):
            self.assertEqual(self.student.call('POST','/enrollments',{'courseId':cid})[0], 201)
        url = '/admin/courses/C002'
        old = self.course('C002')
        first = self.course('C001')
        colliding = dict(old, day=first['day'], startPeriod=first['startPeriod'], endPeriod=first['endPeriod'])
        status, body, _ = self.admin.call('PUT', url, colliding)
        self.assertEqual((status, body['error']['code']), (409, 'schedule_conflict'))
        for cid in ('C001','C002'):
            self.assertIn(cid, body['error']['message'])
        self.assertEqual(self.course('C002'), old)
        _, _, headers = self.student.call('GET','/enrollments')
        try:
            self.assertEqual(self.admin.call('PUT',url,dict(old,day=7,startPeriod=7,endPeriod=8))[0],200)
            _, data, after = self.student.call('GET','/enrollments')
            self.assertNotEqual(headers['ETag'], after['ETag'])
            self.assertEqual(next(e['course']['day'] for e in data['items'] if e['course']['id']=='C002'),7)
        finally:
            self.assertEqual(self.admin.call('PUT',url,old)[0],200)

    def test_admin_credit_edits_keep_existing_schedules_valid(self):
        for cid in ('C001','C002','C003','C008'):
            self.assertEqual(self.student.call('POST','/enrollments',{'courseId':cid})[0],201)
        course = self.course('C002')
        self.assertEqual(self.admin.call('PUT','/admin/courses/C002',dict(course,credits=12))[0],409)
        _, term, _ = self.admin.call('GET','/admin/term')
        term.pop('id', None)
        self.assertEqual(self.admin.call('PUT','/admin/term',dict(term,creditLimit=8))[0],409)
        self.assertEqual(self.course('C002')['credits'],course['credits'])

    def test_last_admin_remains_active_with_both_update_methods(self):
        url='/admin/users/A001'
        _, data, _ = self.admin.call('GET','/admin/users?q=A001')
        user=data['items'][0]
        self.assertEqual(data['activeAdminCount'],1)
        body={key:user[key] for key in ('name','role','status','department')}
        for method, path, fields in [('PUT',url,dict(body,role='STUDENT')),
                                      ('PUT',url,dict(body,status='DISABLED')),
                                      ('PATCH',url+'/status',{'status':'DISABLED'})]:
            status, err, _=self.admin.call(method,path,fields)
            self.assertEqual((status,err['error']['code']),(409,'last_active_admin'))
        self.assertEqual(self.admin.call('GET','/admin/stats')[0],200)

    def test_enroll_and_reschedule_cannot_commit_a_conflict(self):
        self.assertEqual(self.student.call('POST','/enrollments',{'courseId':'C001'})[0],201)
        original=self.course('C002')
        try:
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
                enroll=pool.submit(self.student.call,'POST','/enrollments',{'courseId':'C002'})
                reschedule=pool.submit(self.admin.call,'PUT','/admin/courses/C002',dict(original,day=1,startPeriod=1,endPeriod=2))
                statuses=(enroll.result()[0],reschedule.result()[0])
            self.assertIn(statuses,((201,409),(409,200)))
        finally:
            self.assertEqual(self.admin.call('PUT','/admin/courses/C002',original)[0],200)

