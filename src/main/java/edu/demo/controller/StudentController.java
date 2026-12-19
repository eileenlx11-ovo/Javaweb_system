package edu.demo.controller;

import com.google.gson.*;
import edu.demo.model.*;
import edu.demo.service.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import static edu.demo.controller.HttpJson.*;

record StudentController(CatalogService catalog, EnrollmentService enrollment) {
    void handle(RouteRegistry.Match match, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean head = "HEAD".equals(req.getMethod());
        String method = head ? "GET" : req.getMethod();
        Identity identity = (Identity) req.getAttribute(Identity.class.getName());
        User user = identity.user();
        var audit = AuditContext.of(req);
        switch (match.route()) {
            case STUDY_PLAN -> {
                send(res, 200, catalog.studentStudyPlan(user.id()), head);
            }
            case COURSES -> {
                String q = parameter(req, "q", 80);
                String scope = parameter(req, "scope", 20);
                String state = parameter(req, "state", 20);
                String category = parameter(req, "category", 40);
                String replacement = parameter(req, "replacement", 36);
                boolean hideCompleted = "true".equalsIgnoreCase(parameter(req, "hideCompleted", 10));
                if (scope.isEmpty()) scope = "all";
                if (state.isEmpty()) state = "all";
                if (!Set.of("all", "plan", "recommended").contains(scope)) bad("课程范围不正确。");
                if (!Set.of("all", "available", "selected", "favorite", "draft").contains(state)) bad("课程筛选条件不正确。");
                send(res, 200, catalog.catalog(user.id(), q, scope, state, category, replacement, hideCompleted), head);
            }
            case COURSES_ITEM_ALTERNATIVES -> {
                String cid = match.id();
                send(res, 200, catalog.courseAlternatives(user.id(), cid), head);
            }
            case COURSES_ITEM -> {
                send(res, 200, catalog.courseDetail(match.id()), head);
            }
            case ENROLLMENTS, ENROLLMENTS_ITEM -> {
                String id = match.id();
                switch (method) {
                    case "GET":
                        EnrollmentList list = enrollment.listEnrollments(user.id());
                        res.setHeader("ETag", EnrollmentService.etag(list.revision()));
                        Object repr = id == null ? list : list.items().stream()
                                .filter(e -> e.id().equals(id)).findFirst()
                                .orElseThrow(() -> new ApiException(404, "enrollment_missing", "选课记录不存在。"));
                        send(res, 200, repr, head);
                        return;
                    case "POST":
                    case "PUT":
                        JsonObject payload = body(req);
                        keys(payload, "courseId");
                        Enrollment item = enrollment.saveEnrollment(user.id(), id, string(payload, "courseId", 20), req.getHeader("If-Match"));
                        audit.detail = (id == null ? "选修课程 " : "更换为课程 ") + item.course().id() + " " + item.course().name();
                        if ("POST".equals(method)) res.setHeader("Location", req.getContextPath() + "/api/enrollments/" + item.id());
                        send(res, "POST".equals(method) ? 201 : 200, item, false);
                        return;
                    case "DELETE":
                        String msg = enrollment.deleteEnrollment(user.id(), id, req.getHeader("If-Match"));
                        audit.detail = (id == null ? "清空全部选课：" : "退选记录 " + id + "：") + msg;
                        res.setStatus(204);
                        return;
                    default:
                        throw new IllegalStateException("unreachable");
                }
            }
            case FAVORITES -> {
                JsonObject p = body(req);
                keys(p, "courseId", "inDraft", "watchSeat", "previousCourseId");
                String cid = string(p, "courseId", 20);
                EnrollmentService.FavoriteChange change = enrollment.upsertFavorite(user.id(), cid,
                        p.has("inDraft") ? optBool(p, "inDraft", false) : null,
                        p.has("watchSeat") ? optBool(p, "watchSeat", false) : null,
                        optString(p, "previousCourseId", 20));
                audit.detail = "更新课程收藏/提醒：" + cid;
                send(res, change.created() ? 201 : 200, Map.of("courseId", cid, "favorited", true,
                        "inDraft", change.inDraft(), "watchSeat", change.watchSeat()), false);
            }
            case FAVORITES_ITEM -> {
                String cid = match.id();
                enrollment.removeFavorite(user.id(), cid);
                audit.detail = "取消收藏课程：" + cid;
                res.setStatus(204);
            }
            case WAITLIST -> {
                JsonObject p = body(req);
                keys(p, "courseId");
                WaitlistEntry entry = enrollment.joinWaitlist(user.id(), string(p, "courseId", 20));
                audit.detail = "加入课程 " + entry.courseId() + " 候补队列（第 " + entry.position() + " 位）";
                send(res, 201, entry, false);
            }
            case WAITLIST_ITEM -> {
                String cid = match.id();
                enrollment.leaveWaitlist(user.id(), cid);
                audit.detail = "退出课程 " + cid + " 候补队列";
                res.setStatus(204);
            }
            default -> throw new IllegalStateException("路由与控制器不匹配");
        }
    }
}
