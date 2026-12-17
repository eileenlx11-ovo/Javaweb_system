package edu.demo.controller;

import edu.demo.service.ApiException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class ApiServlet extends HttpServlet {
    private SessionController session;
    private StudentController student;
    private TeacherController teacher;
    private AdminController admin;

    @Override public void init() throws ServletException {
        var services = AppContext.services(getServletContext());
        String release;
        try (var marker = ApiServlet.class.getResourceAsStream("/release.txt")) {
            if (marker == null || (release = new String(marker.readAllBytes(), StandardCharsets.UTF_8).strip()).isEmpty())
                throw new ServletException("缺少应用版本，请检查 src/main/resources/release.txt");
        } catch (IOException e) {
            throw new ServletException("无法读取应用版本", e);
        }
        session = new SessionController(services.auth(), services.catalog(), services.notifications(), services.admin(), release);
        student = new StudentController(services.catalog(), services.enrollment());
        teacher = new TeacherController(services.teacher());
        admin = new AdminController(services.admin());
    }

    @Override protected void service(HttpServletRequest req, HttpServletResponse res) throws IOException {
        try {
            if (req.getDispatcherType() == DispatcherType.ERROR) {
                Object status = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
                int code = status instanceof Integer value ? value : 500;
                throw new ApiException(code, code == 404 ? "resource_missing" : "server_error",
                        code == 404 ? "资源不存在。" : "服务暂时不可用，请稍后再试。");
            }
            var match = RouteRegistry.match(RouteRegistry.normalizedPath(req));
            if (match == null) throw new ApiException(404, "resource_missing", "接口或资源不存在。");
            if (!match.route().allows(req.getMethod())) {
                res.setHeader("Allow", match.route().allowHeader());
                throw new ApiException(405, "method_not_allowed", "此资源不支持该 HTTP 方法。");
            }
            switch (match.route().area) {
                case SESSION -> session.handle(match, req, res);
                case STUDENT -> student.handle(match, req, res);
                case TEACHER -> teacher.handle(match, req, res);
                case ADMIN -> admin.handle(match, req, res);
            }
        } catch (Exception e) {
            HttpJson.failure(req, res, e);
        }
    }
}
