# 选课系统 · Listener 操作日志

系统使用 Java Servlet 提供 REST 接口，前端通过 Fetch 获取 JSON 数据。课程、选课记录和账号保存在 H2 数据库中。请求监听器记录业务操作，并将日志追加到本地文件。

## 运行环境

Windows、JDK 17 或更高版本、Apache Tomcat 9、Python 3。启动脚本通过 JAVA_HOME 和 CATALINA_HOME 定位 JDK 和 Tomcat。项目已包含所需的 H2 和 Gson 依赖。

## 启动系统

1. 完整解压项目，双击 [scripts/start-all.bat](scripts/start-all.bat)。
2. 打开[选课系统](http://127.0.0.1:18281/)。前端使用 18281 端口，后端使用 18280 端口。
3. 本地测试账号包括学生 `student01`、教师 `teacher01` 和管理员 `admin`，初始密码为 `123456`。管理员可在「批次与时间」设置选课时段，在「操作日志」按操作人和课程编号查询记录。

首次启动时系统会在 `data/student-registration.mv.db` 创建数据库并写入初始数据。后续启动沿用原数据库。

## 日志记录

[web.xml](backend/src/main/webapp/WEB-INF/web.xml) 注册请求监听器。Tomcat 在请求开始和结束时分别调用 [OperationLogListener](backend/src/main/java/edu/demo/listener/OperationLogListener.java) 的 `requestInitialized` 和 `requestDestroyed`。[BusinessOperation](backend/src/main/java/edu/demo/listener/BusinessOperation.java) 按 HTTP 方法和接口路径筛选业务请求。[ResponseStatusFilter](backend/src/main/java/edu/demo/filter/ResponseStatusFilter.java) 将响应状态码传给监听器。操作人取自已有认证流程确认的身份，未取得身份的请求标为未登录访客。业务 Servlet 保持原样。

系统以 UTF-8 编码向 `logs/operation.log` 逐行追加记录。每行包含北京时间、操作人、客户端 IP、请求方法、访问地址、状态码、耗时（毫秒）和操作类型。静态资源、健康检查与自动轮询不计入业务日志。请求正文、密码和 Cookie 不写入日志。

## 功能验证

双击 [scripts/demo-listener.bat](scripts/demo-listener.bat) 可在独立的 Tomcat 实例和测试数据库上执行四项请求。脚本临时设置测试批次，核对文本日志与数据库记录，完成后关闭测试实例。测试不改变日常选课记录。

| 操作 | 请求 | 预期状态码 |
| --- | --- | --- |
| 未登录访问 | `GET /api/courses` | 401 |
| 用户登录 | `POST /api/session` | 201 |
| 查询课程 | `GET /api/courses?q=C002&state=all` | 200 |
| 提交选课 | `POST /api/enrollments` | 201 |

测试端口为 18480 和 18405。独立测试日志保存在 `.artifacts/listener-demo/runtime/logs/operation.log`，再次运行时在原文件末尾追加记录。

完整测试入口为 [scripts/test-rest.ps1](scripts/test-rest.ps1)。文档索引：[业务需求与规则](docs/requirements.md)、[系统架构与分层设计](docs/architecture.md)、[技术债与问题清单](docs/tech-debt.md)、[接口说明](docs/api.md)、[依赖与许可](THIRD-PARTY.md)。

## 旧版数据迁移

先正常关闭原项目并备份原目录，再把整个 `data` 目录复制到解压后的新项目中，最后启动。只有空库才生成演示账号和选课记录。

v4 首次升级前会生成 `student-registration.before-v5.zip`。同门课程已有正式选课的，预选转为收藏。只预选了多个平行班的，按原记录时间保留最近的一个，时间相同则保留编号靠前的班。其他班仍可在「收藏与候补」找到，原有余量提醒不变。v3 升级会先保留 `before-v4.zip`，并补充原演示库的培养方案与批次。

## 预置学期与测试账号

示例采用四年制本科和北京时间。2026–2027 学年第一学期的十二月安排是分年级补退选，教务可在「批次与时间」修改。正式选课、换课、退课及加入候补须在适用时段内。学生可以提前查课、收藏和预排。

| 学生入口 | 年级 | 演示补退选窗口（2026 年，北京时间） |
| --- | --- | --- |
| student02 | 2023 级 | 12 月 8 日 09:00 至 10 日 17:00 |
| student01 | 2024 级 | 12 月 11 日 09:00 至 12 日 17:00 |
| student07 | 2025 级 | 12 月 13 日 09:00 至 14 日 17:00 |
| student13 | 2026 级 | 12 月 15 日 09:00 至 16 日 17:00 |

在登录页展开「演示账号」可以一键填入账号。可用用户名或学工号登录，例如 `student07` 和 `S007` 对应同一位学生，演示账号初始密码为 `123456`。教师 `teacher01` 可查看授课名单、下载中文点名册、发布公告、提交扩容或换教室申请。`admin` 负责审批、调剂、课程与账号维护、批次设置和日志查询。

## 培养方案和预选

- 「我的培养方案」按入学年级和专业匹配，列出八学期课程。展开通识教育、学科基础、专业教育和实践教学，可查课程性质、建议学期、修读状态及本学期教学班。
- 各模块的必修课须通过，限选和任选按该模块的最低选修学分认定。在读课程与已获学分分开统计。方案外的成绩可以查看。方案、学分要求和批次日期均为教学示例。
- 「本学期建议」按专业、入学年级和当前学期筛选已开班且尚未通过的课程。「培养方案内」显示该年级方案中本学期开班的全部课程。「全部课程」也包含方案外开课。分类数量按教学班统计，平行班在列表中归到同一门课程。
- 同一门课的多个教学班共用 `courseGroup`，选课时按组限制。预选 C001 后，点 C009 的「预选换到此班」并确认即可换班。预选不占名额。正式选课时，系统会重新核对批次、余量、学分与时间冲突。满员课程可在允许的批次内申请候补。
- 在「已选课程与课表」中，点预选课名可以查看其他教学班，点 × 可移出预选。两门课时间重叠时，课表会列出冲突课程、班号和重叠时段。正式课和预选课分开标记。
- 「下载课表 PDF」和浏览器打印都采用横向周课表，跟随「显示预选」的设置。左侧为示例作息时间，学校实际时间可在 `frontend/timetable.js` 的 `periods` 中修改，页面和导出同步生效。
