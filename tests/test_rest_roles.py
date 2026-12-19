"""三角色间的正常协作。每个用例在全新的测试库或独立课程上操作。"""
import uuid
import unittest
from test_rest_http import Client

class RolesTest(unittest.TestCase):
    def setUp(self):
        self.admin=Client(); self.admin.login('admin')
        self.teacher=Client(); self.teacher.login('teacher01')
        self.student=Client(); self.student.login()
        self.cid='X'+uuid.uuid4().hex[:8]
        self.room='测试教室'+self.cid
        self.course={'id':self.cid,'name':'周末综合实践','courseGroup':self.cid,'teacherId':'T001','credits':1,
                     'capacity':1,'minStudents':0,'category':'实践教学','day':7,'startPeriod':11,
                     'endPeriod':12,'location':self.room,'description':'跨角色测试'}
        self.assertEqual(self.admin.call('POST','/admin/courses',self.course)[0],201)
    def tearDown(self):
        listing=self.admin.call('GET','/admin/courses/'+self.cid+'/students')[1].get('students',[])
        for row in listing:
            self.admin.call('DELETE','/admin/enrollments/'+row['enrollmentId'])
        self.assertEqual(self.admin.call('DELETE','/admin/courses/'+self.cid)[0],204)

    def test_teacher_notice_waitlist_and_approval(self):
        self.assertEqual(self.admin.call('POST','/admin/enrollments',{'studentId':'S003','courseId':self.cid})[0],201)
        self.assertEqual(self.student.call('POST','/waitlist',{'courseId':self.cid})[0],201)
        self.assertEqual(self.student.call('POST','/favorites',{'courseId':self.cid,'inDraft':True,'watchSeat':True})[0],201)
        options=self.student.call('GET','/courses/'+self.cid+'/alternatives')[1]
        self.assertIn('sameCourseOthers',options)
        self.assertEqual(self.student.call('DELETE','/waitlist/'+self.cid)[0],204)
        self.assertEqual(self.student.call('POST','/waitlist',{'courseId':self.cid})[0],201)
        data={'courseId':self.cid,'requestedCapacity':2,'requestedLocation':self.room+'B','reason':'有学生候补'}
        code,request,_=self.teacher.call('POST','/teacher/capacity-requests',data)
        self.assertEqual(code,201)
        path='/admin/capacity-requests/'+request['id']
        self.assertEqual(self.admin.call('PATCH',path,{'decision':'APPROVED','adminNote':''})[0],200)
        self.assertEqual(self.admin.call('PATCH',path,{'decision':'APPROVED'})[0],409)
        roster=self.teacher.call('GET','/teacher/courses/'+self.cid+'/students')[1]
        self.assertEqual({s['studentId'] for s in roster['students']},{'S001','S003'})
        self.assertEqual((roster['course']['capacity'],roster['course']['location']),(2,self.room+'B'))
        schedule=self.student.call('GET','/enrollments')[1]
        self.assertNotIn(self.cid,[r['id'] for r in schedule['draftCourses']])
        self.assertNotIn(self.cid,[r['courseId'] for r in schedule['waitlists']])
        favorite=next(c for c in self.student.call('GET','/courses?state=favorite')[1]['items'] if c['id']==self.cid)
        self.assertTrue(favorite['selected'] and favorite['watchSeat'] and not favorite['inDraft'])
        self.assertEqual(self.teacher.call('PUT','/teacher/courses/'+self.cid+'/teaching-info',
          {'gradingPolicy':'期末报告','textbook':'实验指导书','contactInfo':'实验室'} )[0],200)
        self.assertEqual(self.teacher.call('POST','/teacher/courses/'+self.cid+'/announcements',
                                         {'title':'上课提醒','content':'请带实验记录'})[0],201)
        messages=self.student.call('GET','/notifications')[1]
        notice=next(n for n in messages['items'] if n['courseId']==self.cid and n['type']=='COURSE_NOTICE')
        self.assertEqual(self.student.call('PATCH','/notifications/'+notice['id'],{'isRead':True})[0],204)
        self.assertTrue(next(n['isRead'] for n in self.student.call('GET','/notifications')[1]['items'] if n['id']==notice['id']))
        self.assertEqual(self.student.call('PATCH','/notifications',{'isRead':True})[0],204)
        self.assertEqual(self.student.call('GET','/notifications')[1]['unreadCount'],0)

    def test_login_accepts_username_or_number_as_one_account(self):
        for name,number in [('student07','S007'), ('teacher01','T001')]:
            original = Client().login(name)[0]['user']
            by_number = Client().login(number)[0]['user']
            self.assertEqual(by_number, original)
            self.assertEqual(by_number['id'], number)
        account={'id':'X'+self.cid,'username':'S007','name':'编号核对','grade':2025,'major':'软件工程','role':'STUDENT','password':'123456'}
        self.assertEqual(self.admin.call('POST','/admin/users',account)[0],409)
        self.assertEqual(self.admin.call('POST','/admin/users',dict(account,id='teacher01',username='Y'+self.cid))[0],409)
        code, data, _ = self.admin.call('POST','/admin/user-imports',{'rows':[account]})
        self.assertEqual((code,data.get('created'),data.get('skipped')),(200,0,1))

    def test_batch_edits(self):
        batches=self.admin.call('GET','/admin/batches')[1]['items']
        first=next(b for b in batches if b['targetGrade']==2024)
        row={k:v for k,v in first.items() if k!='id'}
        self.assertEqual(self.admin.call('POST','/admin/batches',dict(row,name='重叠年级批次',targetGrade=2025))[0],409)
        self.assertEqual(self.admin.call('POST','/admin/batches',dict(row,targetGrade=2022))[0],400)
        row.update(name='专业补退选',targetMajor='软件工程')
        status,created,_=self.admin.call('POST','/admin/batches',row)
        self.assertEqual(status,201)
        url='/admin/batches/'+created['id']
        self.assertEqual(self.admin.call('PUT',url,dict(row,name='软件工程补退选'))[0],200)
        self.assertEqual(self.admin.call('DELETE',url)[0],204)

    def test_closed_window_allows_drafts(self):
        student=Client();student.login('student07')
        self.assertFalse(student.call('GET','/enrollments')[1]['summary']['selectionOpen'])
        self.assertEqual(student.call('POST','/favorites',{'courseId':self.cid,'inDraft':True,'watchSeat':True})[0],201)
        self.assertIn(self.cid,[c['id'] for c in student.call('GET','/enrollments')[1]['draftCourses']])
        self.assertEqual(student.call('POST','/enrollments',{'courseId':self.cid})[0],409)
        self.assertEqual(student.call('DELETE','/favorites/'+self.cid)[0],204)
        self.assertEqual(self.teacher.call('GET','/teacher/courses/C002/students')[0],403)
        self.assertEqual(student.call('GET','/admin/stats')[0],403)

    def test_reject_and_admin_log(self):
        request=self.teacher.call('POST','/teacher/capacity-requests',{'courseId':self.cid,'requestedCapacity':1,
             'requestedLocation':self.room+'B','reason':'只换教室'})[1]
        path='/admin/capacity-requests/'+request['id']
        self.assertEqual(self.admin.call('PATCH',path,{'decision':'REJECTED'})[0],400)
        self.assertEqual(self.admin.call('PATCH',path,{'decision':'REJECTED','adminNote':'场地预留'})[0],200)
        self.assertEqual(self.teacher.call('GET','/teacher/courses/'+self.cid+'/students')[1]['course']['location'],self.room)
        self.assertTrue(self.admin.call('GET','/admin/logs?method=PATCH')[1]['items'])

    def test_import_grade_numbers_and_password_change(self):
        sid='Q'+uuid.uuid4().hex[:8]
        user={'id':sid,'username':sid,'name':'演示学生','grade':'2025','major':'软件工程','role':'STUDENT','password':'123456'}
        self.assertEqual(self.admin.call('POST','/admin/user-imports',{'rows':[user,user]})[1]['created'],1)
        student=Client(); self.assertEqual(student.login(sid)[0]['user']['grade'],2025)
        self.assertEqual(student.call('PUT','/account/password',{'oldPassword':'123456','newPassword':'classroom-new'})[0],200)
        self.assertEqual(Client().call('POST','/session',{'username':sid,'password':'classroom-new'})[0],201)
        cid=self.cid+'B'
        new=dict(self.course,id=cid,day='6',credits='2',capacity='20',startPeriod='9',endPeriod='10')
        result=self.admin.call('POST','/admin/course-imports',{'rows':[dict(new,credits='不是整数'),new]})[1]
        self.assertEqual((result['created'],result['skipped'],len(result['errors'])),(1,1,1))
        self.assertEqual(self.admin.call('DELETE','/admin/courses/'+cid)[0],204)

