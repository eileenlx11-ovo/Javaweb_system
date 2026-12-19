# 教务选课平台

学生选课、教师授课与教务管理共用一个应用。浏览器从同一个 WAR 加载 HTML、CSS、JavaScript 和 `./api` 接口，无需另开前端端口。

## 快速运行

准备 **JDK 17+、Maven 3.9+、Tomcat 10.1、MySQL 8.0.19+（8.0 系列）**，让 `JAVA_HOME` 指向 JDK、`CATALINA_HOME` 指向 Tomcat。以下命令在仓库根目录执行。

1. 在 MySQL 客户端建库，先导入表结构和公共目录。只有本地演示库才执行最后一行。正式库首次创建管理员的办法见 [数据库说明](db/README.md)。

```sql
CREATE DATABASE IF NOT EXISTS student_registration CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE student_registration;
SOURCE db/schema.sql
SOURCE db/catalog-seed.sql
SOURCE db/demo-users.sql
```

2. 在启动 Tomcat 的 PowerShell 窗口配置连接。URL 中关闭 TLS 的参数仅供本机开发。正式部署使用 `COURSE_APP_MODE=prod`，新密码至少 12 位，本地默认至少 6 位。

```powershell
$env:COURSE_DB_URL = 'jdbc:mysql://127.0.0.1:3306/student_registration?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false'
$env:COURSE_DB_USER = '<业务数据库用户名>'
$env:COURSE_DB_PASSWORD = '<业务数据库密码>'
$env:COURSE_APP_MODE = 'dev'
```

3. 构建并部署到新准备的 Tomcat 实例。Maven 自动解析依赖并运行单元测试。

```powershell
mvn clean package
Copy-Item -LiteralPath 'target\student-registration.war' -Destination "$env:CATALINA_HOME\webapps\"
& "$env:CATALINA_HOME\bin\catalina.bat" run
```

4. 在浏览器打开 [选课平台](http://127.0.0.1:8080/student-registration/)，保留地址末尾的斜杠。[健康检查](http://127.0.0.1:8080/student-registration/api/health) 会实际查询当前学期。[门户接口](http://127.0.0.1:8080/student-registration/api/public/portal) 应能返回 69 个教学班。

Windows 也可在完成第 2 步后用 `scripts/start-webapp.ps1` 构建并启动独立 Tomcat 实例，默认运行目录为 `.artifacts/tomcat-10`，HTTP 端口 8080，关闭端口 8005。可用 `-Maven` 指定本地 `mvn.cmd`。该方式和第 3 步选择一种即可。

## 演示账号

| 身份 | 用户名 | 可验证的功能 |
| --- | --- | --- |
| 学生 | `student01` 至 `student13` | 查课、同课换班、预选、候补、周课表与学分进度 |
| 教师 | `teacher01` 至 `teacher12` | 本人名单、点名册、教学说明、公告、扩容与换教室申请 |
| 教务 | `admin` | 账号、排课、批次、审批、CSV 导入、调剂与日志 |

演示密码统一为 `123456`，也可用学工号登录。公共目录保留原始的 **2026 年 12 月 8 日至 16 日** 分年级批次（北京时间）。超出时间窗时仍可查课、收藏和预选。要演示正式选课，可由管理员在“批次与时间”调整学期窗口和对应年级的批次，或使用下面的隔离测试流程。示例中 C001 和 C009 是平行班，C007 有候补和待审批扩容申请。

## 四层分工

- [View](src/main/webapp/) 使用原生 HTML、CSS、JavaScript 模块和 fetch。课堂点名册、课表 PDF 使用随包的浏览器资源。
- [Controller](src/main/java/edu/demo/controller/) 负责 Servlet、Filter、Listener、路由、Cookie、CSRF、ETag 和 JSON。只有 AppContext 负责装配服务与 DAO。
- [Service](src/main/java/edu/demo/service/) 负责身份、课程目录、选课、教师、教务和通知六个领域，决定事务边界并执行选课与学分规则。
- [DAO](src/main/java/edu/demo/dao/) 独占 JDBC、MySQL 配置、参数化查询和事务连接。[Model](src/main/java/edu/demo/model/) 提供领域记录与响应视图，登录凭据不进入响应。

操作日志逐行追加到 `COURSE_LOG_DIR`、`student.logDir` 或默认的 `<catalina.base>/logs/operation.log`，同时写入 `operation_logs`。用访客查课、学生登录、查询和选课后，可在教务的操作日志页对照文件核查。探活、门户、自动轮询和成功的日志查询不会产生记录。

## 测试

```powershell
mvn test
python -X utf8 tests/test_rest_architecture.py
node --check src/main/webapp/app.js
node tests/attendance_pdf_check.cjs
```

JUnit 5 测试无需运行 MySQL 或 Tomcat。首次使用 Maven 需要下载依赖。Python 检查目录、同源地址和静态资源，Node 22.12+ 检查前端及 PDF。

**完整 HTTP 回归会改动测试数据。** 另建一个空的 MySQL 测试库，按上述顺序导入三份 SQL。在新的终端设置专属 `COURSE_DB_URL`、用户和密码。下列流程用独立端口和日志目录，先核对原始批次，再按测试当天的时间开放 2024 级。

```powershell
$env:REST_TEST_URL = 'http://127.0.0.1:18082/student-registration/api'
$env:COURSE_LOG_DIR = "$PWD\.artifacts\rest-test\runtime\logs"
.\scripts\start-webapp.ps1 -Port 18082 -ShutdownPort 18006 -RuntimeDir .artifacts\rest-test\runtime
.\scripts\test-rest.ps1 -Http
```

重启持久化和三角色浏览器检查也使用该测试实例。先运行 `python tests/persistence_http.py prepare`，正常重启同一个测试实例后执行 `python tests/persistence_http.py check`。保持该数据，设置 `REST_UI_URL=http://127.0.0.1:18082/student-registration/` 后执行 `node tests/academic_ui.cjs`。浏览器测试需要可加载 Playwright 的 Node 环境和已缓存的 Chromium，可用 `PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH` 指定浏览器。

## 文档

[业务规则和验收矩阵](docs/requirements.md) · [架构与并发设计](docs/architecture.md) · [API 契约](docs/api.md) · [数据库与 IDEA 配置](db/README.md) · [部署和回退](deploy/README.md) · [第三方依赖](THIRD-PARTY.md) · [技术债](docs/tech-debt.md)
