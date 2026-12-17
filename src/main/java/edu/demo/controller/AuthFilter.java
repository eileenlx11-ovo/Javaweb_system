package edu.demo.controller;

import edu.demo.model.Identity;
import edu.demo.service.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;

public final class AuthFilter implements Filter {
    private AuthService auth;
    private TeacherService teacher;

    @Override public void init(FilterConfig config) {
        var services = AppContext.services(config.getServletContext());
        auth = services.auth();
        teacher = services.teacher();
    }

    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var req = (HttpServletRequest) request;
        try {
            authorize(req);
        } catch (RuntimeException error) {
            HttpJson.failure(req, (HttpServletResponse) response, error);
            return;
        }
        chain.doFilter(request, response);
    }

    private void authorize(HttpServletRequest req) {
        String path = RouteRegistry.normalizedPath(req);
        String method = req.getMethod();
        var match = RouteRegistry.match(path);
        var required = RouteRegistry.access(match, method, path);
        if (required == RouteRegistry.Access.PUBLIC) return;
        var identity = auth.current(HttpJson.cookie(req, "STUDENT_SESSION"));
        if (identity == null)
            throw new ApiException(401, "authentication_required", "未登录或登录已失效，请先登录。");

        req.setAttribute(Identity.class.getName(), identity);
        var user = identity.user();
        AuditContext.of(req).operator = user;
        if (!user.isActive())
            throw new ApiException(403, "account_disabled", "该账号已被管理员禁用，请联系管理员。");
        if (!"GET".equals(method) && !"HEAD".equals(method)
                && !identity.csrfToken().equals(req.getHeader("X-CSRF-Token")))
            throw new ApiException(403, "csrf_invalid", "操作凭据无效，请刷新页面后重试。");
        if (required != RouteRegistry.Access.USER && !required.name().equals(user.role()))
            throw new ApiException(403, "role_forbidden", "当前账号无权访问此功能。");

        if (required == RouteRegistry.Access.TEACHER && match != null && match.id() != null
                && !teacher.isCourseOwnedByTeacher(match.id(), user.id())) {
            if (!teacher.courseExists(match.id()))
                throw new ApiException(404, "course_missing", "课程不存在。");
            throw new ApiException(403, "data_ownership_forbidden", "您只能查看或管理本人所授课程的数据。");
        }
    }
}
