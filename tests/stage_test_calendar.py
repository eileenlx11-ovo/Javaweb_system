"""给专用 HTTP 测试库设置相对当前时间的批次，保证跨日期可重复运行。"""
import time
from test_rest_http import BASE, Client

if BASE not in ('http://127.0.0.1:18082/student-registration/api', 'http://127.0.0.1:18480/student-registration/api'):
    raise RuntimeError('仅可使用隔离测试实例')
admin = Client()
admin.login('admin')
term = admin.call('GET','/admin/term')[1]
term.pop('id')
now = int(time.time()*1000)
day = 86400000
term.update(selectionStart=now-5*day, selectionEnd=now+9*day)
assert admin.call('PUT','/admin/term',term)[0] == 200
fixtures=admin.call('GET','/admin/batches')[1]['items']
for batch in fixtures:
    assert admin.call('DELETE','/admin/batches/'+batch['id'])[0] == 204
for b in fixtures:
    start,end = {2023:(-4,-3),2024:(-1,1),2025:(2,3),2026:(4,5)}[b['targetGrade']]
    bid=b.pop('id')
    b.update(startTime=now+start*day,endTime=now+end*day)
    assert admin.call('POST','/admin/batches',b)[0] == 201
print('PASS isolated test calendar: 2024 open, 2025/2026 preview only')

