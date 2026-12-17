"""分批选课、培养方案和课程分类的公开契约，在专用演示库上运行。"""
import unittest
from collections import Counter
from test_rest_http import Client


class AcademicPortalTest(unittest.TestCase):
    def test_demo_calendar(self):
        status, portal, _ = Client().call('GET', '/public/portal')
        self.assertEqual(status, 200)
        batches = sorted(portal['batches'], key=lambda b: b['startTime'])
        self.assertEqual([b['targetGrade'] for b in batches], [2023, 2024, 2025, 2026])
        for earlier, later in zip(batches, batches[1:]):
            self.assertLess(earlier['endTime'], later['startTime'])

    def test_exact_plans_and_offerings(self):
        for username in ['student01', 'student02', 'student03', 'student07', 'student09','student13']:
            with self.subTest(username=username):
                student = Client()
                user = student.login(username)[0]['user']
                plan = student.call('GET', '/study-plan')[1]
                self.assertEqual((plan['grade'], plan['major']), (user['grade'], user['major']))
                self.assertEqual(len(plan['modules']), 4)
                self.assertEqual({p['recommendedTerm'] for p in plan['planItems']},
                                 {f'第{i}学期' for i in range(1,9)})
                self.assertEqual(sum(m['earned'] for m in plan['modules']), plan['completedCredits'])
                self.assertEqual(sum(m['required'] for m in plan['modules']), plan['planTotalCredits'])
                self.assertEqual(len({p['courseGroup'] for p in plan['planItems']}), len(plan['planItems']))
                catalog = student.call('GET', '/courses')[1]
                self.assertEqual({c['name']:c['classCount'] for c in catalog['categories']},
                                 dict(Counter(row['category'] for row in catalog['items'])))
                self.assertGreater(len(student.call('GET','/courses?state=plan')[1]['items']),0)

    def test_graduate_has_no_formal_window(self):
        student = Client()
        student.login('student10')
        summary = student.call('GET', '/enrollments')[1]['summary']
        self.assertFalse(summary['selectionOpen'])
        self.assertEqual(student.call('POST','/enrollments',{'courseId':'C001'})[0],409)

