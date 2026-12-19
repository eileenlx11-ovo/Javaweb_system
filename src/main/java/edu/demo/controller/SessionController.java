package edu.demo.controller;

import com.google.gson.*;
import edu.demo.model.*;
import edu.demo.service.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import static edu.demo.controller.HttpJson.*;

record SessionController(AuthService authService, CatalogService catalog, NotificationService notifications,
                         AdminService admin, String release) {
    void handle(RouteRegistry.Match match, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean head = "HEAD".equals(req.getMethod());
        String method = head ? "GET" : req.getMethod();
        Identity identity = (Identity) req.getAttribute(Identity.class.getName());
        User user = identity == null ? null : identity.user();
        var audit = AuditContext.of(req);
        res.setIntHeader("X-Password-Min-Length", PasswordUtil.minimumLength());
        switch (match.route()) {
            case ROOT -> {
                String api = req.getContextPath() + "/api";
                send(res, 200, Map.of("links", Map.of(
                        "portal", api + "/public/portal",
                        "health", api + "/health",
                        "session", api + "/session",
                        "courses", api + "/courses",
                        "enrollments", api + "/enrollments"
                )), head);
            }
            case HEALTH -> {
                admin.getTerm();
                send(res, 200, Map.of("status", "ok", "storage", "database", "architecture", "DAO+JDBC+Filter",
                        "release", release, "instance", System.getProperty("student.instance", "")), head);
            }
            case PUBLIC_PORTAL -> {
                send(res, 200, catalog.publicPortal(), head);
            }
            case SESSION -> {
                String sessionCookie = cookie(req, "STUDENT_SESSION");
                String rememberCookie = cookie(req, "REMEMBER_STUDENT");
                switch (method) {
                    case "POST" -> login(req, res, sessionCookie, rememberCookie);
                    case "DELETE" -> {
                        authService.remove(sessionCookie, rememberCookie);
                        clearCookies(req, res);
                        audit.detail = "用户退出登录：" + user.username();
                        res.setStatus(204);
                    }
                    default -> send(res, 200, sessionView(identity), head);
                }
            }
            case ACCOUNT_PASSWORD -> {
                JsonObject p = body(req);
                keys(p, "oldPassword", "newPassword");
                authService.changePassword(user.id(), string(p, "oldPassword", 128), string(p, "newPassword", 128));
                audit.detail = "修改个人密码成功";
                send(res, 200, Map.of("message", "密码修改成功，下次登录请使用新密码。"), false);
            }
            case NOTIFICATIONS, NOTIFICATIONS_ITEM -> {
                boolean collection = match.id() == null;
                if ("PATCH".equals(method)) {
                    JsonObject payload = body(req);
                    keys(payload,"isRead");
                    if (!optBool(payload,"isRead",false)) bad("请提供 isRead=true 标记已读。");
                    if (collection) notifications.markAllNotificationsRead(user.id());
                    else notifications.markNotificationRead(user.id(),match.id());
                    res.setStatus(204);
                } else send(res,200,notifications.listNotifications(user.id()),head);
            }
            default -> throw new IllegalStateException("路由与控制器不匹配");
        }
    }

    private record SessionView(User user, User student, String csrfToken, long expiresAt) {}

    private SessionView sessionView(Identity identity) {
        return new SessionView(identity.user(), identity.user(), identity.csrfToken(), identity.expiresAt());
    }

    private void login(HttpServletRequest req, HttpServletResponse res, String session, String remembered)
            throws IOException {
        boolean restore = false;
        boolean remember = false;
        String username = "", password = "";
        try {
            var payload = body(req);
            restore = payload.has("source");
            if (restore) {
                keys(payload, "source");
                if (!"cookie".equals(string(payload, "source", 20))) bad("凭据来源不正确。");
            } else {
                keys(payload, "username", "password", "remember");
                username = string(payload, "username", 80).trim();
                password = string(payload, "password", 128);
                if (payload.has("remember") && payload.get("remember").isJsonNull()) bad("保持登录参数必须为布尔值。");
                remember = optBool(payload, "remember", false);
            }
        } catch (IOException | RuntimeException error) {
            clearCookies(req, res);
            if (session != null || remembered != null) authService.remove(session, remembered);
            throw error;
        }
        AuthService.Issued issued;
        try {
            issued = authService.create(username, password, remember, restore, session, remembered);
        } catch (RuntimeException error) {
            if (!restore) clearCookies(req, res);
            throw error;
        }
        var audit = AuditContext.of(req);
        audit.operator = issued.identity().user();
        audit.detail = (restore ? "Cookie 恢复登录：" : "密码登录：") + audit.operator.username();
        setCookie(req, res, "STUDENT_SESSION", issued.sessionToken(), -1);
        if (!restore) setCookie(req, res, "REMEMBER_STUDENT", Objects.toString(issued.rememberToken(), ""),
                remember ? AuthService.REMEMBER_SECONDS : 0);
        res.setHeader("Location", req.getContextPath() + "/api/session");
        send(res, 201, sessionView(issued.identity()), false);
    }
}
