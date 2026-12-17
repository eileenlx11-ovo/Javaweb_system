# MySQL 初始化与自检

选用 MySQL 8.0.19 或更新的 8.0 版本，以支持 `VALUES ROW` 表值构造器并强制执行 `CHECK` 约束。已在 MySQL 8.0.37 验证。Maven 会自动引入驱动 `com.mysql:mysql-connector-j:8.4.0`。

## 初始化

从仓库根目录启动 MySQL 命令行客户端，使用有建库建表权限的账号，进入客户端后执行下面的 SQL。`SOURCE` 路径相对客户端启动目录。

```sql
CREATE DATABASE IF NOT EXISTS student_registration
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE student_registration;
SOURCE db/schema.sql
SOURCE db/catalog-seed.sql
```

- `schema.sql` 声明 16 张 InnoDB 表及索引、外键与约束。学工号、用户名、班号和课程组按二进制排序规则区分大小写。已存在的表会保留原结构，升级旧表需另做迁移。
- `catalog-seed.sql` 写入当前学期、4 个批次、12 份禁用教师档案、69 个教学班、4 个专业 × 4 届学生的培养方案和 64 条模块规则。教师档案未设置可用口令。正式使用前由管理员核对课表、批次和学期日期。
- **仅限独立演示库**，再执行 `SOURCE db/demo-users.sql`。该脚本加入管理员、13 名学生、历史成绩、25 条选课记录、预选、候补、扩容申请、公告和通知，并为没有设置过密码的初始教师档案启用演示密码。演示账号密码均为 `123456`。

两份数据脚本各在一个事务内执行。重跑会补齐缺少的初始行，已有同键行不会被重置。不要在已经办理退选、撤销候补等操作的库上反复导入演示数据，以免补回主动移除的样例。应用启动和 DAO 构造都不执行初始化或迁移。

## 正式库的首个管理员

不导入演示数据。在可信终端用 JDK 17+ 打包后执行 `java -cp target/classes deploy/CloudInit.java`，输入两遍独立的 12–64 位密码，终端只输出 PBKDF2 摘要。将下面的占位符替换成整行摘要，在已选中的正式库中执行一次。首位管理员可在页面为教师设置独立密码、启用档案并导入学生。

```sql
INSERT INTO users (id, username, name, role, status, department, grade, major, password_hash, created_at)
VALUES ('A001','admin','教务管理员','ADMIN','ACTIVE','教务处',0,'教务管理',
        '<完整 PBKDF2 摘要>', UNIX_TIMESTAMP() * 1000);
```

## 配置 Tomcat 进程

使用已配置的 MySQL 业务账号，正常运行只需要本库相应的查询、新增、更新和删除权限。不要把真实密码放入源码、WAR、命令行参数或版本库。

在 Windows PowerShell 设置当前终端的进程环境，再从该终端启动 Tomcat。示例 URL 只适用于本机开发，远程连接应使用受信任证书和主机名校验。

```powershell
$env:COURSE_DB_URL = 'jdbc:mysql://127.0.0.1:3306/student_registration?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false'
$env:COURSE_DB_USER = '<业务数据库用户名>'
$env:COURSE_DB_PASSWORD = '<业务数据库密码>'
$env:COURSE_APP_MODE = 'dev'
```

- IntelliJ IDEA 选择 Tomcat Server 的本地运行配置，在 Environment variables 逐项填入上面四个变量，部署 WAR，Application context 设为 `/student-registration`。仅在 Maven 配置中设置变量不会传到独立的 Tomcat 进程。
- 独立 Tomcat 10.1 可将配置交给启动它的进程环境。Windows 服务由服务管理器传入，Linux 示例见 [部署说明](../deploy/README.md)。改完后重新启动该实例以载入环境。
- 环境变量优先，测试时可回退到 `course.db.url`、`course.db.user`、`course.db.password`、`course.app.mode` 系统属性。默认 dev 新密码 6–64 位，prod 为 12–64 位。
- 同源页面无需跨域配置。额外来源用 `COURSE_ALLOWED_ORIGINS` 或 `student.origins`，按逗号列出完整来源，不带路径。日志目录用 `COURSE_LOG_DIR` 或 `student.logDir`，默认写入 Tomcat 实例的 `logs/operation.log`。

## 自检

使用与应用相同的数据库账号连接，核对下列查询。空库初始化公共目录后应看到 1 个学期、69 个教学班、16 组专业与年级、64 条模块规则、0 名学生、0 条选课。另导入演示数据后应有 13 名学生、25 条选课。

```sql
SELECT VERSION(), DATABASE();
SELECT COUNT(*) FROM terms WHERE id=1;
SELECT COUNT(*) FROM courses;
SELECT COUNT(DISTINCT major, grade) FROM study_plans;
SELECT COUNT(*) FROM study_module_rules;
SELECT COUNT(*) FROM users WHERE role='STUDENT';
SELECT COUNT(*) FROM enrollments;
```

部署后访问 [健康检查](http://127.0.0.1:8080/student-registration/api/health)，它会实际读取当前学期。正常返回 HTTP 200 和 `status=ok`。再访问 [公开门户](http://127.0.0.1:8080/student-registration/api/public/portal) 核对 `classCount` 和批次。若为 503，检查 Tomcat 进程的配置、数据库连接、权限和初始化顺序，查看容器日志中的底层错误。
