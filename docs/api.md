# JSON 接口

同一 WAR 下页面使用相对路径 `./api`，默认地址为 http://127.0.0.1:8080/student-registration/api 。下表路径相对于该地址。前端带上会话 Cookie，登录后写请求另带 X-CSRF-Token。对现有选课记录的修改及删除需要 If-Match，取值来自 GET /enrollments 的 ETag。

| 方法 | 资源 | 用途 |
| --- | --- | --- |
| GET | /health、/public/portal | 服务状态、学期、分年级批次、课程数与教学班数 |
| GET、POST、DELETE | /session | 当前身份、建立或恢复会话、退出 |
| PUT | /account/password | 更新个人密码 |
| GET、PATCH | /notifications | 通知列表及未读数、全标已读 |
| PATCH | /notifications/{id} | 单条标为已读，正文为 `{"isRead":true}`，整批标记使用同一正文 |
| GET | /study-plan | 本人年级和专业的方案模块、认定学分、修读课程和学期成绩 |
| GET | /courses | 按 q、category、scope、state、replacement、hideCompleted 查询。scope 取 all、recommended、plan，state 取 all、available、selected、draft、favorite。两者默认 all，组合时取交集 |
| GET | /courses/{id}、/courses/{id}/alternatives | 课程说明、公告、平行班及同类替代 |
| GET、POST、DELETE | /enrollments | 我的课表与预选、选课、清空已选 |
| GET、PUT、DELETE | /enrollments/{id} | 单条选课、换班、退课 |
| POST | /favorites、/waitlist | 保存收藏或预选与余量提醒、加入候补 |
| DELETE | /favorites/{courseId}、/waitlist/{courseId} | 取消收藏、退出候补 |
| GET | /teacher/courses、/teacher/courses/{id}/students | 当前教师的教学班、申请记录、本人所授班级名单及分布 |
| PUT | /teacher/courses/{id}/teaching-info | 保存教学说明 |
| POST | /teacher/courses/{id}/announcements、/teacher/capacity-requests | 发布公告、提交扩容或换教室申请 |
| GET | /admin/stats、/admin/logs | 教务概览、筛选操作日志 |
| GET、POST | /admin/users、/admin/courses、/admin/batches | 查询列表、新增账号或教学班或选课批次 |
| PUT | /admin/users/{id} | 更新账号信息 |
| PATCH | /admin/users/{id}/status | 启用或停用账号 |
| PUT、DELETE | /admin/courses/{id}、/admin/batches/{id} | 编辑或删除教学班、编辑或删除批次 |
| GET | /admin/courses/{id}/students、/admin/capacity-requests | 教学班名单、审批列表 |
| PATCH | /admin/capacity-requests/{id} | 审批申请，并在同一事务内更新容量、教室、候补和通知 |
| POST、DELETE | /admin/enrollments（POST）、/admin/enrollments/{id}（DELETE） | 教务手工补选、退课 |
| GET、PUT | /admin/term | 查询、更新学期规则 |
| POST | /admin/user-imports、/admin/course-imports | 批量导入，响应给出成功、跳过数量及行级原因 |

GET 接口也接受 HEAD。浏览器会话使用 `STUDENT_SESSION`，保持登录使用 `REMEMBER_STUDENT`。所有角色的登录、恢复登录和会话查询统一返回 `user`、`csrfToken`、`expiresAt`。门户和会话响应通过 `X-Password-Min-Length` 告知页面本次部署的密码最低位数。

查询成功返回 200，新选课或新会话返回 201，退课或退出成功返回 204。400 表示参数有误，401 表示需要登录，403 表示无权操作，404 表示资源不存在，409 表示未到批次、已满、冲突或已审批。缺少版本标记返回 428，版本过期返回 412。数据库连接或查询失败返回 `503 database_unavailable`，其他内部错误返回 `500 server_error`。所有错误共用 `error.status`、`error.code`、`error.message` 三个字段。前端从 `error.message` 读取业务原因。

## 操作日志

教务登录后可通过 `GET /admin/logs` 按操作人 `operator`、关键词 `action`、请求方法 `method` 和结果 `result` 筛选。关键词会匹配操作类型、地址和详情。结果为 SUCCESS、DENIED 或 FAILED。默认最多返回 100 条，可用 `limit` 指定 1 至 200 条。

请求监听器记录业务接口的请求时间、操作人、客户端 IP、方法、应用内地址、耗时、状态码与操作详情。仅保留查询接口已知的筛选字段，不采集请求正文、密码、Cookie 及认证头。静态文件、预检、HEAD、探活、首页批次、自动查询会话和通知不记录。成功读取操作日志也不会新增一条日志。课堂演示步骤见 [README](../README.md)。

## 同课换班和时间冲突

- `POST /session` 的 `username` 可以填用户名或学工号。历史账号发生歧义时以原用户名为准。新增和导入时会检查两者是否与其他账户重名。
- 课程目录与替代班返回 `reasonCode`，分别用 AVAILABLE、WINDOW_CLOSED、ALREADY_COMPLETED、ALREADY_SELECTED、SAME_SUBJECT、TIME_CONFLICT、CREDIT_LIMIT、COURSE_FULL 表示可选、窗口关闭、已修、已选、同课、时间冲突、学分超限、已满。`reason` 仅用于展示。
- `POST /favorites` 发送 `{"courseId":"C001","inDraft":true}` 即可预选。首次创建收藏返回 201，更新已有收藏返回 200。未传的 `watchSeat` 和 `inDraft` 保持原值。
- C001 与 C009 属于同一门课程。只提交 C009 预选会收到 409。确认换班后提交 `{"courseId":"C009","inDraft":true,"previousCourseId":"C001"}`。服务端核对原班仍在预选中，换班不影响收藏和提醒。如果另一个窗口已经换班，会返回 409，页面重新查询。
- `GET /enrollments` 返回 `items` 和 `draftCourses`。不同课允许预选时段重叠。正式选课、换课、教务补选和候补递补均检查时间与课程组。正式选中后会同步清理同课的预选和候补。
- `PUT /enrollments/{id}` 的 `id` 是原选课记录编号。请求带上 `GET /enrollments` 返回的版本标记作为 `If-Match`，正文为新班的 `courseId`。校验失败时保留原班。
