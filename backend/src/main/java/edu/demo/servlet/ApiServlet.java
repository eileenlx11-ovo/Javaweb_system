package edu.demo.servlet;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import edu.demo.dao.jdbc.*;
import edu.demo.model.Models.*;
import edu.demo.service.AuthService;
import edu.demo.service.CourseService;
import edu.demo.util.ApiException;
import edu.demo.util.Database;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.*;
import javax.servlet.DispatcherType;
import javax.servlet.RequestDispatcher;
import javax.servlet.ServletException;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** 核心 REST API 分发器（保留 release.txt 校验与全三角色扩展接口）。 */
public final class ApiServlet extends HttpServlet {
    private static final Gson JSON = new Gson();
    private String release = "v3";
    private Database db;
    private AuthService authService;
    private CourseService courseService;

    @Override
    public void init() throws ServletException {
        try (var marker = ApiServlet.class.getResourceAsStream("/release.txt")) {
            if (marker != null) {
                release = new String(marker.readAllBytes(), StandardCharsets.UTF_8).trim();
            }
        } catch (IOException e) {
            throw new ServletException("无法读取项目版本", e);
        }
        this.db = (Database) getServletContext().getAttribute("database");
        JdbcUserDao userDao = new JdbcUserDao();
        JdbcSessionDao sessionDao = new JdbcSessionDao();
        this.authService = new AuthService(db, userDao, sessionDao);
        this.courseService = new CourseService(
                db, userDao, sessionDao, new JdbcTermDao(), new JdbcBatchDao(),
                new JdbcCourseDao(), new JdbcStudyPlanDao(), new JdbcEnrollmentDao(),
                new JdbcFavoriteDao(), new JdbcWaitlistDao(), new JdbcNotificationDao(),
                new JdbcTeacherActionDao(), new JdbcOperationLogDao()
        );
    }

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse res) throws IOException {
        try {
            if (req.getDispatcherType() == DispatcherType.ERROR) {
                Object status = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
                int code = status instanceof Integer ? (Integer) status : 500;
                throw new ApiException(code, code == 404 ? "resource_missing" : "server_error",
                        code == 404 ? "资源不存在。" : "服务暂时不可用，请稍后再试。");
            }
            route(req, res);
        } catch (ApiException e) {
            req.setAttribute("audit.detail", e.getMessage());
            error(res, e.status, e.code, e.getMessage());
        } catch (SQLException e) {
            getServletContext().log("数据库请求失败", e);
            req.setAttribute("audit.detail", "数据库操作异常");
            error(res, 503, "database_unavailable", "数据服务暂时不可用，请稍后再试。");
        } catch (Exception e) {
            getServletContext().log("API 请求失败", e);
            req.setAttribute("audit.detail", "系统内部异常");
            error(res, 500, "server_error", "系统暂时无法处理操作，请稍后再试。");
        }
    }

    private void route(HttpServletRequest req, HttpServletResponse res) throws Exception {
        String path = req.getServletPath();
        String method = req.getMethod();
        boolean head = "HEAD".equalsIgnoreCase(method);
        if (head) method = "GET";

        // 1. 公共端点
        if ("/api".equals(path) || "/api/".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, Map.of("links", Map.of(
                    "portal", "/api/public/portal",
                    "health", "/api/health",
                    "session", "/api/session",
                    "courses", "/api/courses",
                    "enrollments", "/api/enrollments"
            )), head);
            return;
        }
        if ("/api/health".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            db.read(c -> Database.scalar(c, "SELECT COUNT(*) FROM schema_version"));
            send(res, 200, Map.of("status", "ok", "storage", "database", "architecture", "DAO+JDBC+Filter",
                    "release", release, "instance", System.getProperty("student.instance", "")), head);
            return;
        }
        if ("/api/public/portal".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, courseService.publicPortal(), head);
            return;
        }

        // 2. 会话
        if ("/api/session".equals(path)) {
            requireMethod(res, method, "GET, HEAD, POST, DELETE, OPTIONS");
            String sessionCookie = cookie(req, "STUDENT_SESSION");
            String rememberCookie = cookie(req, "REMEMBER_STUDENT");
            if ("POST".equals(method)) {
                JsonObject body = body(req);
                boolean restore = body.has("source");
                String username = "", password = "";
                boolean remember = false;
                if (restore) {
                    keys(body, "source");
                    if (!"cookie".equals(string(body, "source", 20))) bad("凭据来源不正确。");
                } else {
                    keys(body, "username", "password", "remember");
                    username = string(body, "username", 80).trim();
                    password = string(body, "password", 128);
                    if (body.has("remember")) {
                        if (!body.get("remember").isJsonPrimitive() || !body.getAsJsonPrimitive("remember").isBoolean()) {
                            bad("保持登录参数必须为布尔值。");
                        }
                        remember = body.get("remember").getAsBoolean();
                    }
                }
                AuthService.Issued issued = authService.create(username, password, remember, restore, sessionCookie, rememberCookie);
                req.setAttribute("audit.operator", issued.identity().user());
                req.setAttribute("audit.detail", (restore ? "Cookie 恢复登录：" : "密码登录：") + issued.identity().user().username());
                setCookie(req, res, "STUDENT_SESSION", issued.sessionToken(), -1);
                if (!restore) {
                    setCookie(req, res, "REMEMBER_STUDENT",
                            issued.rememberToken() == null ? "" : issued.rememberToken(),
                            remember ? AuthService.REMEMBER_SECONDS : 0);
                }
                res.setHeader("Location", req.getContextPath() + "/api/session");
                send(res, 201, sessionView(issued.identity()), false);
                return;
            }
            Identity identity = (Identity) req.getAttribute("identity");
            if ("DELETE".equals(method)) {
                authService.remove(sessionCookie, rememberCookie);
                setCookie(req, res, "STUDENT_SESSION", "", 0);
                setCookie(req, res, "REMEMBER_STUDENT", "", 0);
                req.setAttribute("audit.detail", "用户退出登录：" + identity.user().username());
                res.setStatus(204);
            } else {
                send(res, 200, sessionView(identity), head);
            }
            return;
        }

        Identity identity = (Identity) req.getAttribute("identity");
        User user = identity.user();

        // 3. 个人密码与站内通知（全角色通用）
        if ("/api/account/password".equals(path)) {
            requireMethod(res, method, "PUT, OPTIONS");
            JsonObject p = body(req);
            keys(p, "oldPassword", "newPassword");
            authService.changePassword(user.id(), string(p, "oldPassword", 128), string(p, "newPassword", 128));
            req.setAttribute("audit.detail", "修改个人密码成功");
            send(res, 200, Map.of("message", "密码修改成功，下次登录请使用新密码。"), false);
            return;
        }
        if ("/api/notifications".equals(path) || path.matches("/api/notifications/[^/]+")) {
            boolean collection = "/api/notifications".equals(path);
            requireMethod(res, method, collection ? "GET, HEAD, PATCH, OPTIONS" : "PATCH, OPTIONS");
            if ("PATCH".equals(method)) {
                JsonObject payload = body(req);
                keys(payload,"isRead");
                if (!optBool(payload,"isRead",false)) bad("请提供 isRead=true 标记已读。");
                if (collection) courseService.markAllNotificationsRead(user.id());
                else courseService.markNotificationRead(user.id(),path.substring("/api/notifications/".length()));
                res.setStatus(204);
            } else send(res,200,courseService.listNotifications(user.id()),head);
            return;
        }

        // 4. 学生：培养计划、课程目录、满员替代推荐、选退课、收藏/余量提醒、候补
        if ("/api/study-plan".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, courseService.studentStudyPlan(user.id()), head);
            return;
        }
        if ("/api/courses".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            String q = parameter(req, "q", 80);
            String state = parameter(req, "state", 20);
            String category = parameter(req, "category", 40);
            String replacement = parameter(req, "replacement", 36);
            boolean hideCompleted = "true".equalsIgnoreCase(parameter(req, "hideCompleted", 10));
            if (state.isEmpty()) state = "all";
            if (!Set.of("all", "available", "selected", "favorite", "plan", "recommended").contains(state)) bad("课程筛选条件不正确。");
            send(res, 200, courseService.catalog(user.id(), q, state, category, replacement, hideCompleted), head);
            return;
        }
        if (path.matches("/api/courses/[^/]+/alternatives")) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            String cid = path.substring("/api/courses/".length(), path.length() - "/alternatives".length());
            send(res, 200, courseService.courseAlternatives(user.id(), cid), head);
            return;
        }
        if (path.matches("/api/courses/[^/]+")) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, courseService.courseDetail(path.substring("/api/courses/".length()), user), head);
            return;
        }
        if ("/api/enrollments".equals(path) || path.matches("/api/enrollments/[^/]+")) {
            String id = "/api/enrollments".equals(path) ? null : path.substring("/api/enrollments/".length());
            requireMethod(res, method, id == null ? "GET, HEAD, POST, DELETE, OPTIONS" : "GET, HEAD, PUT, DELETE, OPTIONS");
            switch (method) {
                case "GET":
                    Map<String, Object> list = courseService.listEnrollments(user.id());
                    res.setHeader("ETag", CourseService.etag(((Number) list.get("revision")).longValue()));
                    Object repr = list;
                    if (id != null) {
                        repr = null;
                        for (Object item : (List<?>) list.get("items")) {
                            if (((Enrollment) item).id().equals(id)) repr = item;
                        }
                        if (repr == null) throw new ApiException(404, "enrollment_missing", "选课记录不存在。");
                    }
                    send(res, 200, repr, head);
                    return;
                case "POST":
                case "PUT":
                    JsonObject payload = body(req);
                    keys(payload, "courseId");
                    Enrollment item = courseService.saveEnrollment(user.id(), id, string(payload, "courseId", 20), req.getHeader("If-Match"));
                    req.setAttribute("audit.detail", (id == null ? "选修课程 " : "更换为课程 ") + item.course().id() + " " + item.course().name());
                    if ("POST".equals(method)) res.setHeader("Location", req.getContextPath() + "/api/enrollments/" + item.id());
                    send(res, "POST".equals(method) ? 201 : 200, item, false);
                    return;
                case "DELETE":
                    String msg = courseService.deleteEnrollment(user.id(), id, req.getHeader("If-Match"));
                    req.setAttribute("audit.detail", (id == null ? "清空全部选课：" : "退选记录 " + id + "：") + msg);
                    res.setStatus(204);
                    return;
                default:
                    throw new IllegalStateException("unreachable");
            }
        }
        if ("/api/favorites".equals(path)) {
            requireMethod(res, method, "POST, OPTIONS");
            JsonObject p = body(req);
            keys(p, "courseId", "inPlan", "watchSeat", "previousCourseId");
            String cid = string(p, "courseId", 20);
            CourseService.FavoriteChange change = courseService.upsertFavorite(user.id(), cid,
                    p.has("inPlan") ? optBool(p, "inPlan", false) : null,
                    p.has("watchSeat") ? optBool(p, "watchSeat", false) : null,
                    optString(p, "previousCourseId", 20));
            req.setAttribute("audit.detail", "更新课程收藏/提醒：" + cid);
            send(res, change.created() ? 201 : 200, Map.of("courseId", cid, "favorited", true,
                    "inPlan", change.inPlan(), "watchSeat", change.watchSeat()), false);
            return;
        }
        if (path.matches("/api/favorites/[^/]+")) {
            requireMethod(res, method, "DELETE, OPTIONS");
            String cid = path.substring("/api/favorites/".length());
            courseService.removeFavorite(user.id(), cid);
            req.setAttribute("audit.detail", "取消收藏课程：" + cid);
            res.setStatus(204);
            return;
        }
        if ("/api/waitlist".equals(path)) {
            requireMethod(res, method, "POST, OPTIONS");
            JsonObject p = body(req);
            keys(p, "courseId");
            WaitlistEntry entry = courseService.joinWaitlist(user.id(), string(p, "courseId", 20));
            req.setAttribute("audit.detail", "加入课程 " + entry.courseId() + " 候补队列（第 " + entry.position() + " 位）");
            send(res, 201, entry, false);
            return;
        }
        if (path.matches("/api/waitlist/[^/]+")) {
            requireMethod(res, method, "DELETE, OPTIONS");
            String cid = path.substring("/api/waitlist/".length());
            courseService.leaveWaitlist(user.id(), cid);
            req.setAttribute("audit.detail", "退出课程 " + cid + " 候补队列");
            res.setStatus(204);
            return;
        }

        // 5. 教师接口
        if ("/api/teacher/courses".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, courseService.teacherCourses(user.id()), head);
            return;
        }
        if (path.matches("/api/teacher/courses/[^/]+/students")) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            String cid = path.substring("/api/teacher/courses/".length(), path.length() - "/students".length());
            send(res, 200, courseService.teacherCourseRoster(user.id(), cid), head);
            return;
        }
        if (path.matches("/api/teacher/courses/[^/]+/teaching-info")) {
            requireMethod(res, method, "PUT, OPTIONS");
            String cid = path.substring("/api/teacher/courses/".length(), path.length() - "/teaching-info".length());
            JsonObject p = body(req);
            keys(p, "gradingPolicy", "textbook", "contactInfo");
            Course updated = courseService.teacherUpdateTeachingInfo(user.id(), cid,
                    optString(p, "gradingPolicy", 200), optString(p, "textbook", 200), optString(p, "contactInfo", 200));
            req.setAttribute("audit.detail", "更新课程 " + cid + " 教学说明");
            send(res, 200, updated, false);
            return;
        }
        if (path.matches("/api/teacher/courses/[^/]+/announcements")) {
            requireMethod(res, method, "POST, OPTIONS");
            String cid = path.substring("/api/teacher/courses/".length(), path.length() - "/announcements".length());
            JsonObject p = body(req);
            keys(p, "title", "content");
            CourseAnnouncement ann = courseService.teacherPublishAnnouncement(user, cid,
                    string(p, "title", 120).trim(), string(p, "content", 500).trim());
            req.setAttribute("audit.detail", "发布课程 " + cid + " 公告：" + ann.title());
            send(res, 201, ann, false);
            return;
        }
        if ("/api/teacher/capacity-requests".equals(path)) {
            requireMethod(res, method, "POST, OPTIONS");
            JsonObject p = body(req);
            keys(p, "courseId", "requestedCapacity", "requestedLocation", "reason");
            CapacityRequest cr = courseService.teacherCreateCapacityRequest(user,
                    string(p, "courseId", 20).trim(), integer(p, "requestedCapacity"),
                    optString(p, "requestedLocation", 100), string(p, "reason", 400).trim());
            String change = cr.currentCapacity() == cr.requestedCapacity() ? "换教室申请" : "扩容申请";
            req.setAttribute("audit.detail", "提交课程 " + cr.courseId() + " " + change);
            send(res, 201, cr, false);
            return;
        }

        // 6. 管理员接口
        if ("/api/admin/stats".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, courseService.adminStats(), head);
            return;
        }
        if ("/api/admin/users".equals(path)) {
            requireMethod(res, method, "GET, HEAD, POST, OPTIONS");
            if ("GET".equals(method)) {
                send(res, 200, courseService.adminListUsers(
                        parameter(req, "role", 20), parameter(req, "status", 20), parameter(req, "q", 80)), head);
                return;
            }
            JsonObject p = body(req);
            keys(p, "id", "username", "name", "role", "department", "grade", "major", "password");
            User created = courseService.adminCreateUser(
                    string(p, "id", 20).trim(), string(p, "username", 80).trim(),
                    string(p, "name", 80).trim(), string(p, "role", 20).trim().toUpperCase(),
                    optString(p, "department", 80), optInt(p, "grade", 2024),
                    optString(p, "major", 80), string(p, "password", 64));
            req.setAttribute("audit.detail", "新增账号：" + created.id() + "（" + created.name() + "）");
            send(res, 201, created, false);
            return;
        }
        if (path.matches("/api/admin/users/[^/]+")) {
            requireMethod(res, method, "PUT, OPTIONS");
            String uid = path.substring("/api/admin/users/".length());
            JsonObject p = body(req);
            keys(p, "name", "role", "status", "department", "grade", "major", "resetPassword");
            User updated = courseService.adminUpdateUser(
                    user.id(), uid, string(p, "name", 80).trim(),
                    string(p, "role", 20).trim().toUpperCase(), string(p, "status", 20).trim().toUpperCase(),
                    optString(p, "department", 80), optInt(p, "grade", 2024),
                    optString(p, "major", 80), optString(p, "resetPassword", 64));
            req.setAttribute("audit.detail", "更新账号 " + uid);
            send(res, 200, updated, false);
            return;
        }
        if (path.matches("/api/admin/users/[^/]+/status")) {
            requireMethod(res, method, "PATCH, OPTIONS");
            String uid = path.substring("/api/admin/users/".length(), path.length() - "/status".length());
            JsonObject p = body(req);
            keys(p, "status");
            String st = string(p, "status", 20).trim().toUpperCase();
            User updated = courseService.adminSetUserStatus(user.id(), uid, st);
            req.setAttribute("audit.detail", ("DISABLED".equals(st) ? "禁用账号 " : "启用账号 ") + uid);
            send(res, 200, updated, false);
            return;
        }
        if ("/api/admin/courses".equals(path)) {
            requireMethod(res, method, "GET, HEAD, POST, OPTIONS");
            if ("GET".equals(method)) {
                send(res, 200, courseService.adminListCourses(parameter(req, "q", 80)), head);
                return;
            }
            JsonObject p = body(req);
            keys(p, "id", "name", "courseGroup", "teacherId", "credits", "capacity", "minStudents",
                    "category", "day", "startPeriod", "endPeriod", "location", "description");
            Course created = courseService.adminCreateCourse(
                    string(p, "id", 20).trim(), string(p, "name", 100).trim(),
                    optString(p, "courseGroup", 40), string(p, "teacherId", 20).trim(),
                    integer(p, "credits"), integer(p, "capacity"), optInt(p, "minStudents", 5),
                    string(p, "category", 80).trim(), integer(p, "day"), integer(p, "startPeriod"),
                    integer(p, "endPeriod"), string(p, "location", 100).trim(), optString(p, "description", 500));
            req.setAttribute("audit.detail", "新增课程 " + created.id() + " " + created.name());
            send(res, 201, created, false);
            return;
        }
        if (path.matches("/api/admin/courses/[^/]+/students")) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            String cid = path.substring("/api/admin/courses/".length(), path.length() - "/students".length());
            send(res, 200, courseService.adminCourseRoster(cid), head);
            return;
        }
        if (path.matches("/api/admin/courses/[^/]+")) {
            requireMethod(res, method, "PUT, DELETE, OPTIONS");
            String cid = path.substring("/api/admin/courses/".length());
            if ("DELETE".equals(method)) {
                courseService.adminDeleteCourse(cid);
                req.setAttribute("audit.detail", "删除课程 " + cid);
                res.setStatus(204);
                return;
            }
            JsonObject p = body(req);
            keys(p, "name", "courseGroup", "teacherId", "credits", "capacity", "minStudents",
                    "category", "day", "startPeriod", "endPeriod", "location", "description");
            Course updated = courseService.adminUpdateCourse(
                    cid, string(p, "name", 100).trim(), p.has("courseGroup") ? optString(p, "courseGroup", 40) : null,
                    string(p, "teacherId", 20).trim(), integer(p, "credits"), integer(p, "capacity"),
                    optInt(p, "minStudents", -1), string(p, "category", 80).trim(),
                    integer(p, "day"), integer(p, "startPeriod"), integer(p, "endPeriod"),
                    string(p, "location", 100).trim(), optString(p, "description", 500));
            req.setAttribute("audit.detail", "更新课程 " + updated.id() + " " + updated.name());
            send(res, 200, updated, false);
            return;
        }
        if ("/api/admin/capacity-requests".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            send(res, 200, Map.of("items", courseService.adminListCapacityRequests(parameter(req, "status", 20))), head);
            return;
        }
        if (path.matches("/api/admin/capacity-requests/[^/]+")) {
            requireMethod(res, method, "PATCH, OPTIONS");
            String rid = path.substring("/api/admin/capacity-requests/".length());
            JsonObject p = body(req);
            keys(p, "decision", "adminNote");
            CapacityRequest reviewed = courseService.adminReviewCapacityRequest(
                    rid, string(p, "decision", 20).trim().toUpperCase(), optString(p, "adminNote", 300));
            String change = reviewed.currentCapacity() == reviewed.requestedCapacity() ? "换教室申请" : "扩容申请";
            req.setAttribute("audit.detail", "审批" + change + " " + rid + " -> " + reviewed.status());
            send(res, 200, reviewed, false);
            return;
        }
        if ("/api/admin/batches".equals(path)) {
            requireMethod(res, method, "GET, HEAD, POST, OPTIONS");
            if ("GET".equals(method)) {
                send(res, 200, Map.of("items", courseService.adminListBatches()), head);
                return;
            }
            JsonObject p = body(req);
            keys(p, "name", "targetGrade", "targetMajor", "startTime", "endTime");
            SelectionBatch saved = courseService.adminSaveBatch(null, string(p, "name", 100).trim(),
                    optInt(p, "targetGrade", 0), optString(p, "targetMajor", 80),
                    longVal(p, "startTime"), longVal(p, "endTime"));
            req.setAttribute("audit.detail", "新增选课批次：" + saved.name());
            send(res, 201, saved, false);
            return;
        }
        if (path.matches("/api/admin/batches/[^/]+")) {
            requireMethod(res, method, "PUT, DELETE, OPTIONS");
            String bid = path.substring("/api/admin/batches/".length());
            if ("DELETE".equals(method)) {
                courseService.adminDeleteBatch(bid);
                req.setAttribute("audit.detail", "删除选课批次 " + bid);
                res.setStatus(204);
                return;
            }
            JsonObject p = body(req);
            keys(p, "name", "targetGrade", "targetMajor", "startTime", "endTime");
            SelectionBatch saved = courseService.adminSaveBatch(bid, string(p, "name", 100).trim(),
                    optInt(p, "targetGrade", 0), optString(p, "targetMajor", 80),
                    longVal(p, "startTime"), longVal(p, "endTime"));
            req.setAttribute("audit.detail", "更新选课批次：" + saved.name());
            send(res, 200, saved, false);
            return;
        }
        if ("/api/admin/enrollments".equals(path)) {
            requireMethod(res, method, "POST, OPTIONS");
            JsonObject p = body(req);
            keys(p, "studentId", "courseId");
            Enrollment e = courseService.adminForceEnroll(string(p, "studentId", 20).trim(), string(p, "courseId", 20).trim());
            req.setAttribute("audit.detail", "教务手工补选：学生 " + string(p, "studentId", 20) + " -> 课程 " + e.course().id());
            send(res, 201, e, false);
            return;
        }
        if (path.matches("/api/admin/enrollments/[^/]+")) {
            requireMethod(res, method, "DELETE, OPTIONS");
            String eid = path.substring("/api/admin/enrollments/".length());
            courseService.adminForceDrop(eid);
            req.setAttribute("audit.detail", "教务手工退课：" + eid);
            res.setStatus(204);
            return;
        }
        if ("/api/admin/user-imports".equals(path) || "/api/admin/course-imports".equals(path)) {
            requireMethod(res, method, "POST, OPTIONS");
            JsonObject p = body(req);
            keys(p, "rows");
            if (!p.has("rows") || !p.get("rows").isJsonArray()) bad("rows 必须为数组。");
            List<Map<String, Object>> rows = new ArrayList<>();
            for (JsonElement elem : p.getAsJsonArray("rows")) {
                if (!elem.isJsonObject()) bad("导入行必须为对象。");
                Map<String, Object> m = JSON.fromJson(elem, Map.class);
                rows.add(m);
            }
            Map<String, Object> result = "/api/admin/user-imports".equals(path)
                    ? courseService.adminImportUsers(rows)
                    : courseService.adminImportCourses(rows);
            req.setAttribute("audit.detail", "批量导入完成：成功 " + result.get("created") + "，跳过 " + result.get("skipped"));
            send(res, 200, result, false);
            return;
        }
        if ("/api/admin/term".equals(path)) {
            requireMethod(res, method, "GET, HEAD, PUT, OPTIONS");
            if ("GET".equals(method)) {
                send(res, 200, courseService.getTerm(), head);
                return;
            }
            JsonObject p = body(req);
            keys(p, "name", "weeks", "creditLimit", "selectionStart", "selectionEnd");
            Term updated = courseService.adminUpdateTerm(
                    string(p, "name", 100).trim(), integer(p, "weeks"), integer(p, "creditLimit"),
                    longVal(p, "selectionStart"), longVal(p, "selectionEnd"));
            req.setAttribute("audit.detail", "更新学期规则：" + updated.name());
            send(res, 200, updated, false);
            return;
        }
        if ("/api/admin/logs".equals(path)) {
            requireMethod(res, method, "GET, HEAD, OPTIONS");
            String limitStr = parameter(req, "limit", 10);
            int limit = 100;
            if (!limitStr.isEmpty()) {
                try { limit = Integer.parseInt(limitStr); } catch (NumberFormatException e) { bad("limit 必须为整数。"); }
            }
            List<OperationLog> logs = courseService.adminSearchLogs(
                    parameter(req, "operator", 80), parameter(req, "action", 80),
                    parameter(req, "method", 10), parameter(req, "result", 20), limit);
            send(res, 200, Map.of("items", logs), head);
            return;
        }

        throw new ApiException(404, "resource_missing", "接口或资源不存在。");
    }

    private static void requireMethod(HttpServletResponse res, String method, String allow) {
        if (!Arrays.asList(allow.split(", ")).contains(method)) {
            res.setHeader("Allow", allow);
            throw new ApiException(405, "method_not_allowed", "此资源不支持该 HTTP 方法。");
        }
    }

    private static Map<String, Object> sessionView(Identity id) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("user", id.user());
        view.put("student", id.user());
        view.put("csrfToken", id.csrfToken());
        view.put("expiresAt", id.expiresAt());
        return view;
    }

    private static String cookie(HttpServletRequest req, String name) {
        String value = null;
        if (req.getCookies() != null) {
            for (Cookie cookie : req.getCookies()) {
                if (cookie.getName().equals(name)) {
                    if (value != null) return null;
                    value = cookie.getValue();
                }
            }
        }
        return value;
    }

    private static void setCookie(HttpServletRequest req, HttpServletResponse res, String name, String value, int age) {
        Cookie cookie = new Cookie(name, value);
        cookie.setPath(req.getContextPath().isEmpty() ? "/" : req.getContextPath());
        cookie.setHttpOnly(true);
        cookie.setSecure(req.isSecure());
        cookie.setMaxAge(age);
        res.addCookie(cookie);
    }

    private static void keys(JsonObject object, String... allowed) {
        if (!new HashSet<>(Arrays.asList(allowed)).containsAll(object.keySet())) bad("请求包含不支持的字段。");
    }

    private static String string(JsonObject object, String key, int max) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) bad("请填写有效的 " + key + "。");
        String text = value.getAsString();
        if (text.isBlank() || text.length() > max) bad(key + " 不能为空或过长。");
        return text;
    }

    private static String optString(JsonObject object, String key, int max) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) bad(key + " 必须为文本。");
        String text = value.getAsString().trim();
        if (text.length() > max) bad(key + " 长度超出限制。");
        return text;
    }

    private static boolean optBool(JsonObject object, String key, boolean def) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return def;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) bad(key + " 必须为布尔值。");
        return value.getAsBoolean();
    }

    private static int integer(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为数字。");
        try { return value.getAsInt(); } catch (NumberFormatException e) { bad(key + " 必须为整数。"); return 0; }
    }

    private static int optInt(JsonObject object, String key, int def) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) return def;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为数字。");
        try { return value.getAsInt(); } catch (NumberFormatException e) { return def; }
    }

    private static long longVal(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) bad(key + " 必须为时间戳数字。");
        try { return value.getAsLong(); } catch (NumberFormatException e) { bad(key + " 必须为长整型。"); return 0; }
    }

    private static String parameter(HttpServletRequest req, String name, int max) {
        String[] values = req.getParameterValues(name);
        if (values == null) return "";
        if (values.length != 1 || values[0].length() > max) bad("查询参数不正确。");
        return values[0].trim();
    }

    private static void bad(String message) { throw new ApiException(400, "invalid_request", message); }

    private static JsonObject body(HttpServletRequest req) throws IOException {
        String type = req.getContentType();
        if (type == null || !type.split(";")[0].trim().equalsIgnoreCase("application/json")) {
            throw new ApiException(415, "json_required", "请使用 application/json 提交请求。");
        }
        byte[] bytes = req.getInputStream().readNBytes(65537);
        if (bytes.length > 65536) throw new ApiException(413, "request_too_large", "请求内容过长。");
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            JsonReader reader = new JsonReader(new StringReader(text));
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) bad("JSON 请求必须是对象。");
            reader.beginObject();
            JsonObject result = new JsonObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if (result.has(name)) bad("JSON 字段不能重复。");
                result.add(name, JsonParser.parseReader(reader));
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) bad("JSON 后不能附带其他内容。");
            return result;
        } catch (JsonParseException | IllegalStateException | IOException e) {
            throw new ApiException(400, "invalid_json", "JSON 格式不正确，请检查请求内容。");
        }
    }

    private static void send(HttpServletResponse res, int status, Object body, boolean head) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        if (!head) res.getWriter().write(JSON.toJson(body));
    }

    private static void error(HttpServletResponse res, int status, String code, String message) throws IOException {
        if (status == 401) res.setHeader("WWW-Authenticate", "Session realm=\"student-registration\"");
        send(res, status, Map.of("error", Map.of("status", status, "code", code, "message", message)), false);
    }
}
