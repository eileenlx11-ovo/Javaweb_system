# 技术债与代码问题追踪清单

本文档独立归档对初始基线（`v5.1-baseline`）的代码审计问题，并已结合**课程硬约束**与**已拍板的 4 项架构演进决策**（Maven + 同 WAR、Tomcat 10.1 / Jakarta Servlet 6.0、独立外部数据库 + 环境变量配置、Maven 保留 Gson）校准所有整改方案与分批路线。

---

## 本次升级结果

下方位置与现状均指重构前的基线。已迁移至 Maven 单 WAR、Jakarta Servlet 6 和外部 MySQL 8，部署原样使用各尺寸的 WebP 资源。重构代码位于 `src/main`，验证入口见 [测试说明](../README.md#测试)。并发锁范围见 [当前请求与事务边界](architecture.md#当前请求与事务边界)。

- TD-03、TD-04 已按角色拆分原生页面模块，按浏览器历史恢复视图。预选在数据库中使用 `in_draft`，接口与页面统一使用 `inDraft`。
- TD-07 的统一路由、控制器拆分及路径归属检查已落地。写事务仍在加锁后重查教师归属，避免检查与更新之间的变更。
- TD-14、TD-15 已拆分校徽、标题、桌面和手机插画。首次导出时加载 PDF 组件和完整中文字体。会话统一使用 `user`，缺失版本标记时停止启动。
- TD-13、TD-16 已由服务端组合筛选课程，页面按原因码识别冲突，通知和错误信息按纯文本显示。

## 治理批次总览

- **批次 1（热修）**：修复已确认的云端 `index.html` 预加载 `campus.png` 404 Bug（`TD-01`）。
- **批次 2（后端四层重构与命名正本清源）**：拆 `CourseService` 与 `ApiServlet`、统一 `plan`/`draft` 命名、单点装配、统一路由与审计元数据、强类型 `record` DTO、隔离 `Connection`/`SQLException` 不越过 DAO 层（`TD-02`、`TD-04`、`TD-07`、`TD-08`、`TD-09`、`TD-11`、`TD-15`）。
- **批次 3（前端模块化与契约加固）**：拆 `app.js` 为原生 ES Modules、后端支持正交 `scope`/`state`、去除前端硬匹配中文提示文本、优化 PDF 与大图资源（`TD-03`、`TD-13`、`TD-14`、`TD-16`）。
- **批次 4（工程化基建升级：Maven + 同 WAR + Tomcat 10.1 + 外部数据库）**：建立 `pom.xml` 与标准目录、升级 `jakarta.servlet.*`、迁至独立外部数据库 + 环境变量 + `db/` 物理拆分公共/演示脚本、废掉双轨手写 `javac` 与正则手术、统一同源 `./api/*` 访问（`TD-05`、`TD-10`、`TD-12`）。
- **批次 5（并发模型收敛与分层单测补齐）**：消除全库 `terms(id=1)` 全局写锁瓶颈、改固定顺序行锁、理清事务隔离级别并补齐 DAO/Service 纯 Java 单测与 `T13` 断库测试（`TD-06`）。

---

## 问题总表（共 16 项）

### P0 · 已确认缺陷

- [x] **`TD-01` 云端构建漏替换 `index.html` 预加载图片导致线上 404**
  - **类别**：真实 Bug
  - **位置**：`frontend/index.html:7`、`deploy/build.py:72-78`
  - **现状**：`deploy/build.py` 将 `campus.png` 转为 `campus.webp` 并替换了两个 CSS 文件中的引用，但漏替换 `index.html` 第 7 行的 `<link rel="preload" as="image" href="./assets/campus.png">`，导致线上每次打开都预加载一个不存在的 PNG。
  - **方案**：同步替换 `index.html` 预加载路径（并在批次 3 直接拆分为独立轻量 WebP/SVG 彻底根治）。
  - **批次**：批次 1

---

### P1 · 高认知成本核心结构问题

- [x] **`TD-02` `CourseService` 为 1,277 行上帝类且存在内部重复**
  - **类别**：职责混乱
  - **位置**：`backend/src/main/java/edu/demo/service/CourseService.java`（1,277 行、13 个构造依赖）
  - **现状**：囊括 7 个业务域；`passedGroups()` 逻辑在 L243/L325/L434 复制 3 遍后才在 L533 抽出；`publicPortal()` 连续查 2 次 `batchDao.findAll(c)`（L171/L179）；`upsertFavorite()` 仅在 `old == null` 时调 `MERGE INTO`（L581–L582）。
  - **方案**：拆分为 `CatalogService`、`EnrollmentService`、`TeacherService`、`AdminService`、`NotificationService`，清理重复查询与死分支。
  - **批次**：批次 2

- [x] **`TD-03` `frontend/app.js` 为 2,379 行单文件巨石**
  - **类别**：职责混乱
  - **位置**：`frontend/app.js`（2,379 行）
  - **现状**：三角色全部视图、全局状态、API 客户端、弹窗/抽屉焦点与 `inert` 管理、手写浏览器历史栈（`visits`/`pageIndex`/`visitId`/`pageRevision`）、CSV 解析全塞在一个 IIFE 内，切页反复覆写 `main.onclick` 并整块 `innerHTML` 重绘。
  - **方案**：不引入第三方框架，改为浏览器原生 ES Modules（`<script type="module">`），拆分为 `js/shared/`（`api.js`、`ui.js`、`timetable.js`、`pdf-export.js`、`csv.js`）与 `js/pages/`（`student.js`、`teacher.js`、`admin.js`），以 URL hash 路由替代手写状态快照栈。
  - **批次**：批次 3

- [x] **`TD-04` 领域词 `plan` 一词两义（培养方案 vs 预选草稿）**
  - **类别**：命名混乱
  - **位置**：`backend/src/main/resources/db/schema.sql:58-100`、`JdbcFavoriteDao.java:38-48`、`frontend/app.js:991-1025`
  - **现状**：`study_plans`、`StudyPlanDao`、`/api/study-plan`、`planType` 指**培养方案**；`favorites.in_plan`、`removeFromPlan`、`planButton`、`toggle-plan` 指**预选草稿**，且同链路又混用 `findDrafts`、`saveDraft`、`draftCourses`。
  - **方案**：全栈统一命名——培养方案独占 `studyPlan`/`plan`，预选草稿统一改名 `draft`（数据库列/表、API 字段、前端函数与属性完全一致）。
  - **批次**：批次 2

- [x] **`TD-05` 双轨手写构建、打包期脆弱正则手术与硬编码本机路径**
  - **类别**：隐式暗雷
  - **位置**：`deploy/build.py:25-147`、`Database.java:23`、`PasswordUtil.java:20`、`scripts/resolve-tools.ps1:27-40`
  - **现状**：PowerShell 与 Python 各维护一套手写 `javac`；`build.py` 用正则与 `startswith` 硬切 SQL/HTML 并断言 `len(init) != 4 or len(more) != 4`；靠打包 `touch` 空文件 `/server-build` 隐式切换生产模式与密码长度；脚本硬编码开发者本机路径 `C:\develop\jdk`、`D:\software\Tomcat\apache-tomcat-9.0.123`。
  - **方案**：引入标准 Maven `pom.xml`（JDK 17 + `jakarta.servlet-api` 6.0.0 `provided` + 外部数据库驱动 + Gson），打标准单 WAR（前后端同应用）；物理拆分 `db/catalog-seed.sql` 与 `db/demo-users.sql`；用显式环境变量（`COURSE_DB_URL`/`COURSE_DB_USER`/`COURSE_DB_PASSWORD`/`COURSE_APP_MODE`）替代空文件开关，清除本机路径硬编码与 `WEB-INF/lib/*.jar` 手动入库。
  - **批次**：批次 4

- [x] **`TD-06` 全库 21 处写操作争抢单行全局锁且事务隔离反直觉**
  - **类别**：隐式暗雷 / 并发瓶颈
  - **位置**：`Database.java:170`、`JdbcTermDao.java:28-31`、`CourseService.java`（21 处 `lockForChanges`）
  - **现状**：收藏、账号管理、批次维护等所有写操作全抢 `SELECT id FROM terms WHERE id=1 FOR UPDATE` 全局单行锁；拿全局锁后选课路径又重复执行行级 `FOR UPDATE`；读事务设为 `SERIALIZABLE` 而写事务设为 `READ_COMMITTED` 且无任何注释。
  - **方案**：迁往外部关系型数据库（MySQL 8.0 / PostgreSQL）后，将非选课写操作移出全局锁；选课/换课/退课/扩容改为按固定顺序加行锁（课程行 + 学生行），统一清晰的事务隔离级别（默认 `READ_COMMITTED` 或显式注释说明），并补充 DAO/Service 并发单测与断库 `T13` 验收测试。
  - **批次**：批次 5

- [x] **`TD-07` `ApiServlet` 685 行巨型 `if` 路由分发 + 重复工具方法 + 归属校验割裂**
  - **类别**：职责混乱
  - **位置**：`ApiServlet.java:80-550`、`AuthFilter.java:110-163`
  - **现状**：`route()` 470 行硬写 `if` + `path.matches()` + `substring` 切片；`cookie`/`readCookie` 与 `error`/`writeError` 在两处重复；教师课程归属校验在 `AuthFilter` 拦截路径参数版接口，在 `CourseService` 又拦截 JSON 体参数版并重复查库一次。
  - **方案**：抽取共享 `HttpJson`；将 `ApiServlet` 拆成薄路由分发器 + 4 个角色子控制器（`Auth`/`Student`/`Teacher`/`Admin`）；保留 `AuthFilter` 统一角色与路径级归属校验（课程硬约束），并在同请求复用已查课程对象避免重复查库。
  - **批次**：批次 2

---

### P2 · 中等抽象失衡与隐藏耦合

- [x] **`TD-08` 路由元数据三处手写同步 + `audit.*` 弱类型字符串传参**
  - **类别**：抽象过度 / 隐式耦合（**受课程硬约束**）
  - **位置**：`ResponseStatusFilter.java`、`OperationLogListener.java`、`BusinessOperation.java`、`AuthFilter.java`、`ApiServlet.java`
  - **现状**：40+ 路由模式在 `AuthFilter`、`ApiServlet`、`BusinessOperation` 三处手写同步；跨组件靠 `"audit.httpStatus"`/`"audit.operator"`/`"audit.detail"` 字符串属性隐式传参。
  - **约束与方案**：保留 `OperationLogListener` 与 `ResponseStatusFilter`（满足 Listener 无侵入记日志硬约束）；抽单一 `RouteRegistry` 同时驱动鉴权、分发与日志分类，并用强类型 `AuditContext` 替代零散字符串键。
  - **批次**：批次 2

- [x] **`TD-09` DAO 层重复装配、`Connection`/`SQLException` 穿透 Service 且残留死方法**
  - **类别**：抽象过度 / 底层泄漏
  - **位置**：`backend/src/main/java/edu/demo/dao/`、`ApiServlet.java:45-53`、`AuthFilter.java:35-43`、`CourseService.java`
  - **现状**：12 个 DAO 接口全将 `java.sql.Connection` 暴露在签名中，导致 Service 层满屏 `throws SQLException` 与手工传连接；`ApiServlet` 和 `AuthFilter` 各自 `new` 一整套 12 个 DAO 与 `CourseService`；存在 3 个未调用方法（`BatchDao.findById`、`OperationLogDao.countAll`、`WaitlistDao.exists`）。
  - **方案**：由启动期 `AppContext` 单点装配单例（`AuthFilter` 仅依赖轻量归属校验服务，杜绝越层装配）；引入 `TransactionManager`（基于 `ThreadLocal` 连接绑定与运行时 `DataAccessException` 转译）彻底隔离 JDBC 细节于 DAO 层内部；删掉 3 个死方法。
  - **批次**：批次 2

- [x] **`TD-10` `Database` 身兼 6 职并按数据指纹猜演示库；`AcademicCalendar` 混入演示 SQL**
  - **类别**：职责混乱
  - **位置**：`Database.java:20-115`、`AcademicCalendar.java:32-52`
  - **现状**：`Database` 混杂监听器、连接池、JDBC 模板、事务、构建标志与 v0–v5 迁移，启动时按 `C001/C009/SP01` 数据特征猜测演示库；`AcademicCalendar` 混入 2026 年 12 月演示批次硬编码 SQL 与魔数时间戳。
  - **方案**：随着切往外部独立数据库（批次 4），将建表与初始化彻底外置到 `db/schema.sql`、`db/catalog-seed.sql`、`db/demo-users.sql` 与 `db/README.md`，应用启动不再自动改写或猜测演示库；`AcademicCalendar` 回归纯日历计算类。
  - **批次**：批次 4

- [x] **`TD-11` `courseView()` 30 键无类型大 Map 强复用**
  - **类别**：抽象过度 / 缺类型契约
  - **位置**：`CourseService.java:128-163`（及 6 处调用点）
  - **现状**：教师列表、管理列表、课程详情 3 处调用传 `false, null, false, "", false, ""` 哑参数硬套 `courseView()`，全靠无类型 `Map<String, Object>` 拼响应。（单学期定位符合课程要求，将各处散落的 `term_id = 1` 收口为统一常量即可。）
  - **方案**：用不可变 Java 17 `record` DTO（如 `CourseSummaryDto`、`StudentCourseDto`、`CourseDetailDto`、`UserCredential`）替代大 `Map`，从编译期隔离敏感字段与接口字段。
  - **批次**：批次 2

- [x] **`TD-12` 隐式端口减一推算与默认 CORS 端口分裂**
  - **类别**：隐式暗雷
  - **位置**：`frontend/config.js:2-3`、`CorsFilter.java:25`、`scripts/start-webapp.ps1:1-2`
  - **现状**：前端靠 `Number(location.port || 18281) - 1` 推算后端端口；`CorsFilter` 默认来源写死 `18081`，启动脚本传 `18281`。
  - **方案**：随批次 4 前后端同 WAR 部署后，前端统一用相对地址 `./api/*` 同源访问，彻底废除端口减一推算与跨端口默认配置分裂。
  - **批次**：批次 4

- [x] **`TD-13` 课程目录 `scope`/`state` 双筛选在前端拼凑二次过滤**
  - **类别**：隐式暗雷 / 职责泄漏
  - **位置**：`frontend/app.js:791-805`、`ApiServlet.java:194-204`
  - **现状**：后端 `/api/courses` 仅接受单一 `state` 参数，前端在 `scope !== 'all'` 时覆盖 `state` 请求后再内存 `.filter()`（且 `draft` 须伪装为 `state=favorite`）。
  - **方案**：后端 `/api/courses` 显式接收正交的 `scope`（`all`/`recommended`/`plan`）与 `state`（`all`/`available`/`selected`/`draft`/`favorite`）查询参数。
  - **批次**：批次 3

- [x] **`TD-16` 前端硬匹配中文错误文案分支与大面积 `innerHTML` 拼接**
  - **类别**：契约脆弱 / 安全风险（借鉴《实验指南（一）》检出）
  - **位置**：`frontend/app.js:1062`（`!c.reason.includes('上课时间冲突')`）及多处视图模板
  - **现状**：前端依赖中文提示文本子串判断是否展示红标，后端一旦调整文案即静默失效；大量动态节点用模板字符串塞进 `innerHTML` 依赖人工不漏写 `esc()`。
  - **方案**：后端在 `StudentCourseDto` 中增加机器可读 `reasonCode`（如 `TIME_CONFLICT`/`COURSE_FULL`/`WINDOW_CLOSED`/`ALREADY_COMPLETED`），前端严格按 HTTP 状态码与 `code`/`reasonCode` 判断；拆分 ES Modules 时对纯文本节点改用 `textContent` / 统一安全渲染辅助函数。
  - **批次**：批次 3

---

### P3 · 资源与命名收尾项

- [x] **`TD-14` `attendance.js` 承担周课表 PDF 且资源体积大；CSS 魔数裁切 5.42 MB 整图**
  - **类别**：命名 / 资源性能
  - **位置**：`frontend/attendance.js`、`frontend/vendor/attendance.ttf`（9.86 MB）、`frontend/assets/campus.png`（5.42 MB）、`frontend/campus.css:20-38`、`frontend/styles.css:183`
  - **现状**：`AttendancePdf` 与 `attendance.ttf` 实际同时导出周课表；CSS 用 `50% 31.15% / 544%`、`50% 26.8% / 1070%` 和多层 `mask-image` 百分比从单张 5.42 MB PNG 抠校徽与背景。
  - **方案**：重命名为 `pdf-export.js` 与 `noto-sans-sc.ttf`；将校徽、标题、背景拆为独立轻量 WebP/SVG 资源。
  - **批次**：批次 3

- [x] **`TD-15` 接口与版本历史残留**
  - **类别**：命名残留
  - **位置**：`ApiServlet.java:30,559-566`
  - **现状**：`sessionView` 同时返回 `user` 与 `student` 指向同一对象；`release` 默认值写死 `"v3"` 与当前版本脱节。
  - **方案**：移除 `student` 冗余键（同步更新测试）；缺失版本文件时快速失败，不静默回退 `"v3"`。
  - **批次**：批次 2
