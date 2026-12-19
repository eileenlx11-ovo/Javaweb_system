# 系统架构与分层设计文档

当前版本为 Maven 3.9 WAR，JDK 17+、Tomcat 10.1、Jakarta Servlet 6.0、MySQL 8.0.19+。以下基线诊断保留用于追溯，实际部署见 [README](../README.md)。

## 当前请求与事务边界

- View 使用 `src/main/webapp` 下的原生静态资源和相对路径 `./api`。Servlet 只映射 `/api` 与 `/api/*`。路径由 `servletPath + pathInfo` 组成，容器错误转发到 `/api/errors`。
- `AppContext` 单次装配 12 个领域 DAO、共享选课规则与六个服务。`RouteRegistry` 共用路径、方法、权限与操作名。`ResponseStatusFilter → CorsFilter → AuthFilter` 后进入 API 分发器，四个子控制器处理会话与公共接口、学生、教师和教务业务。
- `OperationLogListener` 根据请求级 `AuditContext` 分别追加 UTF-8 文件、委托 AdminService 入库。身份只从鉴权结果或成功登录读取。两个写入互不依赖，均在业务事务之外。
- 每笔读写使用单独的 JDBC 连接，隔离级别为 `READ_COMMITTED`。服务层通过 `Transactions` 划定范围，DAO 在当前线程取连接。提交、回滚、移除线程绑定和关闭连接由 TransactionManager 处理。数据访问异常转成 HTTP 503。
- 选退换、候补、调剂、审批先按班号排序锁相关教学班，再按学工号排序锁学生。释放名额前还纳入候补和提醒接收人，改课纳入受影响的原班学生。获取锁后重新核对版本、资格和容量。候补优先级独立按 `created_at, id` 决定。读课表时在读取 revision 时持学生共享锁，防止课表与 ETag 不属于同一次提交。
- 校验学分上限的事务共享读取学期行，允许并行，改学期时先更新再核对上限，失败回滚。普通收藏、通知、账号启停不锁学期。账号名尚无对应行时用按标识排序的 MySQL 命名锁防止跨字段重名。排课资源调整与错峰批次各自使用独立的维护锁。命名锁随事务专用的物理连接关闭而释放。
- 正式选课和预选共享同课互斥规则。数据库用 `favorites.in_draft` 表示预选，JSON 使用 `inDraft`。培养方案和学分进度使用 `study_plans`、`study_module_rules` 与强类型视图。

---

## 1. 不可触碰的课程硬约束

所有架构升级和重构必须守住以下底线：

1. **无重型应用框架**：后端基于标准 Jakarta Servlet / Filter / Listener + 原生 JDBC，不引入 Spring/Spring Boot、MyBatis/Hibernate/JPA 等应用框架；前端坚持原生 HTML + CSS + JavaScript（ES Modules）+ `fetch`（无 JSP、无 Vue/React）。
2. **严格 RESTful 规范**：URL 使用资源名词（无动词），查询走 `GET`，写操作走 `POST`/`PUT`/`PATCH`/`DELETE`，标准 HTTP 状态码配合机器可读错误码。
3. **单学期定位**：系统面向单个活动学期运行。
4. **Filter 统一权限与数据归属校验**：由 `AuthFilter` 统一检查登录态、账号状态、CSRF、角色权限与教师课程归属。
5. **Listener 无侵入操作日志**：保留 `OperationLogListener`（`ServletRequestListener`），在不改业务 Servlet 核心逻辑的前提下记录业务日志，持续追加写入本地文件并入库供管理员检索。

---

## 2. 已拍板的 4 项演进决策与指南取舍

### 2.1 四项最终技术决策

| 维度 | 现状（`v5.1-baseline`） | 演进目标（已确认） |
| --- | --- | --- |
| **1. 构建与部署** | 无 Maven，PowerShell + Python 双轨手写 `javac`；前后端分端口运行（`18281`/`18280`） | **标准 Maven 3.9 WAR 项目（`pom.xml`）+ 前后端同 WAR 部署**（`src/main/webapp/`，前端统一 `./api/*` 同源相对路径） |
| **2. 容器与规范** | Apache Tomcat 9 + `javax.servlet.*` | **Apache Tomcat 10.1 + Jakarta Servlet 6.0（`jakarta.servlet.*`）** |
| **3. 数据库与配置** | 嵌入式 H2 文件库 + `terms(id=1)` 全局写锁 + 路径写进 `conf/student-database.txt` | **独立外部关系型数据库服务（MySQL 8.0）+ 进程环境变量配置**（`COURSE_DB_URL`、`COURSE_DB_USER`、`COURSE_DB_PASSWORD`）+ 独立可复现 `db/` 脚本与 `db/README.md` |
| **4. JSON 序列化** | 手动提交 `gson-2.13.2.jar` 到 `WEB-INF/lib/` | **通过 Maven `pom.xml` 显式声明并保留 Gson**（40+ 复杂嵌套接口确保转义安全） |

### 2.2 对《实验指南（一）》的借鉴与取舍

- **吸收的 8 项优秀实践**：
  1. 标准 Maven WAR + 前后端同 WAR 同源部署（消除 `config.js` 端口盲猜、CORS 折腾与双轨编译脚本）；
  2. 严格的 View / Controller / Service / DAO 四层“允许/禁止”红线，禁止越层调用和跨层大杂烩 `util` 包；
  3. **数据库技术细节完全封闭在 DAO 层**：不向 Service 暴露 `java.sql.Connection`、SQL 方言或受检 `SQLException`，基础异常转为运行时异常由顶层统一映射为 HTTP `500`/`503`；
  4. **敏感模型与外部安全模型物理隔离**：DAO 向 `AuthService` 传递含口令哈希的内部 `UserCredential` record，对外全部输出强类型 `record` DTO（替代 30 键无类型 `Map`）；
  5. 前端按 HTTP 状态码 + 机器可读 `code` 分支，**杜绝依赖中文提示文案做业务判断**，优先安全 DOM 操作；
  6. 数据库配置环境变量化 + 独立 `db/` 建库脚本和 `db/README.md`，保证脱离原开发者电脑也能一键重建；
  7. 基础设施异常不伪装业务失败（断库必须返 `500`/`503`，严禁返回 `401` 或空列表），落实分层自测（DAO → Service → HTTP → UI）；
  8. 标准化 `README.md`（环境版本、建库、部署、四层职责、验收清单、已知问题）。
- **明确不照搬的 6 项教学简化项**：不削减现有三角色与扩展业务、不用明文密码、不退回动词 URL/表单登录、不手写 JSON 替换 Gson、不打 4 个独立源码 ZIP 包、不放弃 `web.xml` 对 Filter/Listener 执行顺序的显式确定性控制。

---

## 3. 历史架构（`v5.1-baseline`）与分层诊断

```mermaid
flowchart TD
    Browser["View：frontend/index.html + app.js(2379行) + timetable.js + attendance.js"]
    subgraph Tomcat["Apache Tomcat 9 (javax.servlet)"]
        Listener["OperationLogListener (ServletRequestListener)"]
        F1["ResponseStatusFilter (回传 audit.httpStatus)"]
        F2["CorsFilter (Origin 校验 + 安全头)"]
        F3["AuthFilter (会话 + CSRF + 角色与教师归属)"]
        Servlet["ApiServlet (685行 单方法路由分发)"]
        AuthSvc["AuthService (109行)"]
        CourseSvc["CourseService (1277行 全业务上帝类 + StudyProgress)"]
        DAOs["12 个 DAO 接口 + 12 个 Jdbc*Dao"]
        DB["Database (连接池 + 事务 + v0-v5 迁移 + SERVER_BUILD)"]
    end
    H2[("嵌入式 H2 student-registration.mv.db")]
    LogFile[("追加文本 logs/operation.log")]

    Browser -->|"跨端口 JSON + Cookie + CSRF + If-Match"| Listener
    Listener -.-> F1
    F1 --> F2 --> F3 --> Servlet
    F3 -->|"重复装配整套 DAO/Service"| AuthSvc
    F3 -->|"重复装配仅查 2 个方法"| CourseSvc
    Servlet --> AuthSvc
    Servlet --> CourseSvc
    AuthSvc --> DAOs
    CourseSvc --> DAOs
    DAOs --> DB --> H2
    Listener --> LogFile
    Listener --> DB
```

**基线核心症结**：系统表面上已有 View / Controller / Service / DAO 四层，但属于**“只横切、未纵切，且底层穿透上层”**：
- View（2,379 行）、Controller（685 行）、Service（1,277 行）各自堆成巨石；
- `java.sql.Connection` 与 `SQLException` 贯穿整个 Service 层；
- 21 处写操作争抢 `terms(id=1)` 全局单行锁，与行级 `FOR UPDATE` 重叠；
- 路由规则分散在 `AuthFilter`、`ApiServlet`、`BusinessOperation` 三处手写同步。

---

## 4. 核心数据模型（16 张表）

```mermaid
erDiagram
    users ||--o{ courses : "teaches"
    terms ||--o{ courses : "term_id"
    users ||--o{ enrollments : "student_id"
    courses ||--o{ enrollments : "course_id"
    users ||--o{ favorites : "student_id"
    courses ||--o{ favorites : "course_id"
    users ||--o{ waitlists : "student_id"
    courses ||--o{ waitlists : "course_id"
    users ||--o{ completed_courses : "student_id"
    users ||--o{ notifications : "user_id"
    courses ||--o{ capacity_requests : "course_id"
    users ||--o{ capacity_requests : "teacher_id"
    courses ||--o{ course_announcements : "course_id"
    users ||--o{ course_announcements : "teacher_id"
    users ||--o{ auth_sessions : "user_id"
    users ||--o{ remember_tokens : "user_id"
    study_plans }o..o{ study_module_rules : "major_grade_module"
    selection_batches {
        varchar id PK
        int target_grade
        varchar target_major
        bigint start_time
        bigint end_time
    }
    operation_logs {
        bigint id PK
        varchar operator_id
        varchar action
        varchar result
    }
```

> 基线的数据库迁移要求：从嵌入式 H2 迁往外部独立关系型数据库（MySQL 8.0）时，须将 H2 特有语法（`MERGE INTO`、`FETCH FIRST 1 ROW ONLY`、`LOCATE`、`DATEDIFF`、`BACKUP TO`）改写为目标外部库的标准 SQL，并把 `favorites.in_plan` 正名为预选草稿字段或独立表（`TD-04`），同时以行级锁（固定顺序锁课程行 + 学生行）取代全库单行 `terms(id=1)` 全局锁（`TD-06`）。

---

## 5. 四层架构与页面模块

页面通过原生 ES Modules 加载。入口负责会话和事件绑定，各角色模块声明自己的栏目。网址片段表示当前栏目，浏览器历史只记录视图选项，返回时重新拉取业务数据。预选统一为 `inDraft`，培养方案使用 `plan`。

```mermaid
flowchart LR
    subgraph View["View 层（src/main/webapp/ 原生 ES Modules）"]
        VShared["js/shared/: api.js / ui.js / timetable.js / pdf-export.js / csv.js"]
        VPages["js/pages/: student.js / teacher.js / admin.js"]
    end
    subgraph Controller["Controller 与 Web 切面层（edu.demo.controller）"]
        Aspect["ResponseStatusFilter -> CorsFilter -> AuthFilter + OperationLogListener"]
        Routes["RouteRegistry（单一路由/角色/审计元数据）"]
        Ctrls["ApiServlet（薄分发） -> Auth / Student / Teacher / Admin Controller"]
        HttpUtil["HttpJson（统一解析、校验、统一状态码与 error.code）"]
    end
    subgraph Service["Service 业务逻辑层（edu.demo.service，无 jakarta.servlet / 无 java.sql）"]
        S1["AuthService"]
        S2["CatalogService + StudyProgress"]
        S3["EnrollmentService（选退换 + 预选草稿 + 候补递补）"]
        S4["TeacherService"]
        S5["AdminService + NotificationService"]
    end
    subgraph DAO["DAO 数据访问层（edu.demo.dao，独占 JDBC / 事务 / 外部库配置）"]
        Tx["TransactionManager + DbConfig（COURSE_DB_URL / USER / PASSWORD）"]
        Repos["领域 DAO（User/Session/TermBatch/Course/StudyPlan/Enrollment/DraftWatch/Waitlist/Notification/TeacherAction/Log）"]
    end
    Model["公共 Model & DTO（edu.demo.model，不可变 record）"]

    View -->|"同源 ./api/* + Cookie + CSRF + If-Match"| Aspect --> Ctrls
    Routes -.-> Aspect
    Routes -.-> Ctrls
    Ctrls --> HttpUtil
    Ctrls --> Service
    Service --> Tx
    Service --> Repos --> Tx
    Ctrls -.-> Model
    Service -.-> Model
    Repos -.-> Model
```

### 5.1 四层职责红线（允许 / 禁止）

| 层级 | 允许职责 | 严格禁止 |
| --- | --- | --- |
| **View** | 渲染界面、用户交互、同源 `fetch('./api/...')`、前端 CSV/PDF 导出、按 HTTP 状态码与 `code` 提示 | 保存密码/令牌到存储；硬匹配中文错误文本做分支；内存补滤后端筛选条件；复制后端学年推算公式 |
| **Controller / Web 切面** | 路由映射、HTTP 参数/JSON 解析与基础校验、Cookie/CSRF/ETag 头处理、Filter 认证/角色/归属检查、Listener 无侵入日志 | 跳过 Service 直接调 DAO 查询数据；编写选课/排课/学分业务规则；重复 `new` 整套依赖 |
| **Service** | 全部业务不变量（6 道选课规则、候补递补、四向排课冲突、审批流、学分认定）、事务边界编排、组装安全 DTO | `import jakarta.servlet.*`；直接 `import java.sql.*` 或抛出 `SQLException`；把密码哈希暴露给 Controller |
| **DAO** | 通过环境变量连接外部数据库、参数化 SQL、结果集映射为 `record`、管理事务连接与资源释放、基础设施异常转译 | 编写业务筛选或权限规则；依赖 Service/Controller/Servlet；连库失败时回退硬编码假数据 |

### 5.2 当前 Maven 目录结构

```text
教务选课平台/
├── pom.xml                           # JDK 17, jakarta.servlet-api 6.0.0 (provided), mysql-connector-j, gson
├── README.md                         # 环境版本、建库、配置、mvn 构建、Tomcat 10.1 部署、四层职责、验收清单、已知问题
├── db/
│   ├── README.md                     # 外部数据库安装、建库、初始化、环境变量示例（占位密码）、连接自检
│   ├── schema.sql                    # 幂等建表脚本
│   ├── catalog-seed.sql              # 公共课程、培养方案与学期目录（与演示账号物理分离）
│   └── demo-users.sql                # 本地演示账号与示例选课数据（生产环境不执行）
├── docs/
│   ├── requirements.md               # 完整业务需求与编号验收矩阵
│   ├── architecture.md               # 本文档
│   ├── tech-debt.md                  # 16 项独立问题追踪清单
│   └── api.md                        # RESTful 接口契约
├── src/
│   ├── main/
│   │   ├── java/edu/demo/
│   │   │   ├── model/                # 不可变 record 实体、内部 UserCredential、强类型视图 DTO
│   │   │   ├── controller/           # ApiServlet、子控制器、Filter、OperationLogListener、RouteRegistry、HttpJson、AppContext
│   │   │   ├── service/              # 6 个领域 Service、StudyProgress、领域异常与校验
│   │   │   └── dao/                  # DbConfig、TransactionManager、领域 DAO（独占 JDBC）
│   │   ├── resources/release.txt        # 版本标记
│   │   └── webapp/                   # View 层（同 WAR 部署）
│   │       ├── index.html
│   │       ├── config.js、app.js
│   │       ├── js/                   # navigation.js、pages/、shared/
│   │       ├── styles.css、campus.css、vendor/
│   │       ├── assets/
│   │       └── WEB-INF/web.xml
│   └── test/                         # 分层验证：DAO/Service 单测 + HTTP 契约测试 + UI 回归
└── deploy/                           # 生产部署脚本与 Caddy / systemd 模板（适配 Tomcat 10.1 + 外部库）
```

---

## 6. Git 管理与协作规范

1. **独立仓库**：本目录独立 Git 管理，远程指向 `https://github.com/eileenlx11-ovo/Javaweb_system.git`，与上层 `javaweb/` 隔离。
2. **基线快照**：重构前纯净代码已固化在标签 `v5.1-baseline`（`9ef3e5b`），随时可回退比对。
3. **分支策略**：`main` 始终保持可构建、测试通过；每个重构批次从 `main` 切独立分支（`fix/td-01-preload-404`、`refactor/01-maven-jakarta-db`、`refactor/02-backend-layers`、`refactor/03-frontend-esm`、`refactor/04-concurrency`），经审码与实跑验证后再合入 `main`。
4. **提交规范**：使用 Conventional Commits（`feat:`/`fix:`/`refactor:`/`docs:`/`test:`/`chore:`）。
5. **跨平台与编码防护**：`.gitignore` 屏蔽 `.artifacts/`、`.tomcat*`、`target/`、`data/`、`dist/`、`logs/` 与 IDE 文件；`.gitattributes` 锁定代码与部署文件为 LF、`*.ps1`/`*.bat` 为 CRLF。
