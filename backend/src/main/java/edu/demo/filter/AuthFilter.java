package edu.demo.filter;

import com.google.gson.Gson;
import edu.demo.dao.jdbc.*;
import edu.demo.model.Models.Identity;
import edu.demo.model.Models.User;
import edu.demo.service.AuthService;
import edu.demo.service.CourseService;
import edu.demo.util.Database;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** 统一认证、角色授权与数据归属检查过滤器。 */
public final class AuthFilter implements Filter {
    private static final Gson JSON = new Gson();
    private AuthService authService;
    private CourseService courseService;
    private ServletContext context;

    @Override
    public void init(FilterConfig filterConfig) {
        this.context = filterConfig.getServletContext();
        Database db = (Database) context.getAttribute("database");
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
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;

        String path = req.getServletPath();
        String method = req.getMethod();

        // 公开端点：门户日程、健康检查、API 根、错误页与登录
        if ("/api".equals(path) || "/api/".equals(path) || "/api/health".equals(path)
                || "/api/public/portal".equals(path) || "/api/errors".equals(path)
                || ("/api/session".equals(path) && "POST".equalsIgnoreCase(method))) {
            chain.doFilter(request, response);
            return;
        }

        String sessionToken = readCookie(req, "STUDENT_SESSION");
        Identity identity;
        try {
            identity = authService.current(sessionToken);
        } catch (SQLException e) {
            context.log("会话校验失败", e);
            writeError(res, 503, "database_unavailable", "数据服务暂时不可用，请稍后再试。");
            return;
        }

        if (identity == null) {
            req.setAttribute("audit.detail", "未登录访问受保护接口：" + method + " " + path);
            writeError(res, 401, "authentication_required", "未登录或登录已失效，请先登录。");
            return;
        }

        User user = identity.user();
        req.setAttribute("identity", identity);
        req.setAttribute("audit.operator", user);

        if (!user.isActive()) {
            req.setAttribute("audit.detail", "已禁用账号尝试访问：" + path);
            writeError(res, 403, "account_disabled", "该账号已被管理员禁用，请联系管理员。");
            return;
        }

        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            if (!identity.csrfToken().equals(req.getHeader("X-CSRF-Token"))) {
                req.setAttribute("audit.detail", "CSRF 校验失败：" + method + " " + path);
                writeError(res, 403, "csrf_invalid", "操作凭据无效，请刷新页面后重试。");
                return;
            }
        }

        // 角色权限与数据归属校验
        if (path.startsWith("/api/admin/") || "/api/admin".equals(path)) {
            if (!user.isAdmin()) {
                req.setAttribute("audit.detail", "非管理员尝试越权访问：" + path);
                writeError(res, 403, "role_forbidden", "无权访问管理员功能（需要管理员角色）。");
                return;
            }
        } else if (path.startsWith("/api/teacher/") || "/api/teacher".equals(path)) {
            if (!user.isTeacher()) {
                req.setAttribute("audit.detail", "非教师尝试越权访问：" + path);
                writeError(res, 403, "role_forbidden", "无权访问教师功能（需要教师角色）。");
                return;
            }
            if (path.matches("/api/teacher/courses/[^/]+/(students|teaching-info|announcements)")) {
                String[] parts = path.split("/");
                String courseId = parts[4];
                try {
                    if (!courseService.courseExists(courseId)) {
                        writeError(res, 404, "course_missing", "课程不存在。");
                        return;
                    }
                    if (!courseService.isCourseOwnedByTeacher(courseId, user.id())) {
                        req.setAttribute("audit.detail", "教师 " + user.name() + " 越权访问非本人课程 " + courseId);
                        writeError(res, 403, "data_ownership_forbidden", "越权访问已被拦截：您只能查看或管理本人所授课程的数据。");
                        return;
                    }
                } catch (SQLException e) {
                    context.log("课程归属校验失败", e);
                    writeError(res, 503, "database_unavailable", "数据服务暂时不可用，请稍后再试。");
                    return;
                }
            }
        } else if (path.startsWith("/api/enrollments") || path.startsWith("/api/favorites")
                || path.startsWith("/api/waitlist") || path.equals("/api/study-plan")) {
            if (!user.isStudent()) {
                req.setAttribute("audit.detail", "非学生角色尝试访问学生接口：" + path);
                writeError(res, 403, "role_forbidden", "仅学生角色可执行选课、培养计划、收藏与候补操作。");
                return;
            }
        }

        chain.doFilter(request, response);
    }

    private static String readCookie(HttpServletRequest req, String name) {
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

    private static void writeError(HttpServletResponse res, int status, String code, String message) throws IOException {
        if (status == 401) res.setHeader("WWW-Authenticate", "Session realm=\"student-registration\"");
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(JSON.toJson(Map.of("error", Map.of(
                "status", status,
                "code", code,
                "message", message
        ))));
    }

    @Override
    public void destroy() { }
}
