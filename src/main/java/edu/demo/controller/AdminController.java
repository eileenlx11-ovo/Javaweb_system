package edu.demo.controller;

import com.google.gson.*;
import edu.demo.model.*;
import edu.demo.service.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import static edu.demo.controller.HttpJson.*;

record AdminController(AdminService admin) {
    void handle(RouteRegistry.Match match, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean head = "HEAD".equals(req.getMethod());
        String method = head ? "GET" : req.getMethod();
        Identity identity = (Identity) req.getAttribute(Identity.class.getName());
        User user = identity.user();
        var audit = AuditContext.of(req);
        switch (match.route()) {
            case ADMIN_STATS -> {
                send(res, 200, admin.adminStats(), head);
            }
            case ADMIN_USERS -> {
                if ("GET".equals(method)) {
                    send(res, 200, admin.adminListUsers(
                            parameter(req, "role", 20), parameter(req, "status", 20), parameter(req, "q", 80)), head);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "id", "username", "name", "role", "department", "grade", "major", "password");
                User created = admin.adminCreateUser(
                        string(p, "id", 20).trim(), string(p, "username", 80).trim(),
                        string(p, "name", 80).trim(), string(p, "role", 20).trim().toUpperCase(),
                        optString(p, "department", 80), optInt(p, "grade", 2024),
                        optString(p, "major", 80), string(p, "password", 64));
                audit.detail = "新增账号：" + created.id() + "（" + created.name() + "）";
                send(res, 201, created, false);
            }
            case ADMIN_USERS_ITEM -> {
                String uid = match.id();
                JsonObject p = body(req);
                keys(p, "name", "role", "status", "department", "grade", "major", "resetPassword");
                User updated = admin.adminUpdateUser(
                        user.id(), uid, string(p, "name", 80).trim(),
                        string(p, "role", 20).trim().toUpperCase(), string(p, "status", 20).trim().toUpperCase(),
                        optString(p, "department", 80), optInt(p, "grade", 2024),
                        optString(p, "major", 80), optionalPassword(p, "resetPassword"));
                audit.detail = "更新账号 " + uid;
                send(res, 200, updated, false);
            }
            case ADMIN_USERS_ITEM_STATUS -> {
                String uid = match.id();
                JsonObject p = body(req);
                keys(p, "status");
                String st = string(p, "status", 20).trim().toUpperCase();
                User updated = admin.adminSetUserStatus(user.id(), uid, st);
                audit.detail = ("DISABLED".equals(st) ? "禁用账号 " : "启用账号 ") + uid;
                send(res, 200, updated, false);
            }
            case ADMIN_COURSES -> {
                if ("GET".equals(method)) {
                    send(res, 200, admin.adminListCourses(parameter(req, "q", 80)), head);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "id", "name", "courseGroup", "teacherId", "credits", "capacity", "minStudents",
                        "category", "day", "startPeriod", "endPeriod", "location", "description");
                Course created = admin.adminCreateCourse(
                        string(p, "id", 20).trim(), string(p, "name", 100).trim(),
                        optString(p, "courseGroup", 40), string(p, "teacherId", 20).trim(),
                        integer(p, "credits"), integer(p, "capacity"), optInt(p, "minStudents", 5),
                        string(p, "category", 80).trim(), integer(p, "day"), integer(p, "startPeriod"),
                        integer(p, "endPeriod"), string(p, "location", 100).trim(), optString(p, "description", 500));
                audit.detail = "新增课程 " + created.id() + " " + created.name();
                send(res, 201, created, false);
            }
            case ADMIN_COURSES_ITEM_STUDENTS -> {
                String cid = match.id();
                send(res, 200, admin.adminCourseRoster(cid), head);
            }
            case ADMIN_COURSES_ITEM -> {
                String cid = match.id();
                if ("DELETE".equals(method)) {
                    admin.adminDeleteCourse(cid);
                    audit.detail = "删除课程 " + cid;
                    res.setStatus(204);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "name", "courseGroup", "teacherId", "credits", "capacity", "minStudents",
                        "category", "day", "startPeriod", "endPeriod", "location", "description");
                Course updated = admin.adminUpdateCourse(
                        cid, string(p, "name", 100).trim(), p.has("courseGroup") ? optString(p, "courseGroup", 40) : null,
                        string(p, "teacherId", 20).trim(), integer(p, "credits"), integer(p, "capacity"),
                        optInt(p, "minStudents", -1), string(p, "category", 80).trim(),
                        integer(p, "day"), integer(p, "startPeriod"), integer(p, "endPeriod"),
                        string(p, "location", 100).trim(), optString(p, "description", 500));
                audit.detail = "更新课程 " + updated.id() + " " + updated.name();
                send(res, 200, updated, false);
            }
            case ADMIN_CAPACITY_REQUESTS -> {
                send(res, 200, Map.of("items", admin.adminListCapacityRequests(parameter(req, "status", 20))), head);
            }
            case ADMIN_CAPACITY_REQUESTS_ITEM -> {
                String rid = match.id();
                JsonObject p = body(req);
                keys(p, "decision", "adminNote");
                CapacityRequest reviewed = admin.adminReviewCapacityRequest(
                        rid, string(p, "decision", 20).trim().toUpperCase(), optString(p, "adminNote", 300));
                String change = reviewed.currentCapacity() == reviewed.requestedCapacity() ? "换教室申请" : "扩容申请";
                audit.detail = "审批" + change + " " + rid + " -> " + reviewed.status();
                send(res, 200, reviewed, false);
            }
            case ADMIN_BATCHES -> {
                if ("GET".equals(method)) {
                    send(res, 200, Map.of("items", admin.adminListBatches()), head);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "name", "targetGrade", "targetMajor", "startTime", "endTime");
                SelectionBatch saved = admin.adminSaveBatch(null, string(p, "name", 100).trim(),
                        optInt(p, "targetGrade", 0), optString(p, "targetMajor", 80),
                        longVal(p, "startTime"), longVal(p, "endTime"));
                audit.detail = "新增选课批次：" + saved.name();
                send(res, 201, saved, false);
            }
            case ADMIN_BATCHES_ITEM -> {
                String bid = match.id();
                if ("DELETE".equals(method)) {
                    admin.adminDeleteBatch(bid);
                    audit.detail = "删除选课批次 " + bid;
                    res.setStatus(204);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "name", "targetGrade", "targetMajor", "startTime", "endTime");
                SelectionBatch saved = admin.adminSaveBatch(bid, string(p, "name", 100).trim(),
                        optInt(p, "targetGrade", 0), optString(p, "targetMajor", 80),
                        longVal(p, "startTime"), longVal(p, "endTime"));
                audit.detail = "更新选课批次：" + saved.name();
                send(res, 200, saved, false);
            }
            case ADMIN_ENROLLMENTS -> {
                JsonObject p = body(req);
                keys(p, "studentId", "courseId");
                Enrollment e = admin.adminForceEnroll(string(p, "studentId", 20).trim(), string(p, "courseId", 20).trim());
                audit.detail = "教务手工补选：学生 " + string(p, "studentId", 20) + " -> 课程 " + e.course().id();
                send(res, 201, e, false);
            }
            case ADMIN_ENROLLMENTS_ITEM -> {
                String eid = match.id();
                admin.adminForceDrop(eid);
                audit.detail = "教务手工退课：" + eid;
                res.setStatus(204);
            }
            case ADMIN_USER_IMPORTS, ADMIN_COURSE_IMPORTS -> {
                JsonObject p = body(req);
                keys(p, "rows");
                if (!p.has("rows") || !p.get("rows").isJsonArray()) bad("rows 必须为数组。");
                List<Map<String, Object>> rows = new ArrayList<>();
                for (JsonElement elem : p.getAsJsonArray("rows")) {
                    if (!elem.isJsonObject()) bad("导入行必须为对象。");
                    Map<String, Object> m = JSON.fromJson(elem, new com.google.gson.reflect.TypeToken<Map<String,Object>>() {});
                    rows.add(m);
                }
                Map<String, Object> result = match.route() == RouteRegistry.ADMIN_USER_IMPORTS
                        ? admin.adminImportUsers(rows)
                        : admin.adminImportCourses(rows);
                audit.detail = "批量导入完成：成功 " + result.get("created") + "，跳过 " + result.get("skipped");
                send(res, 200, result, false);
            }
            case ADMIN_TERM -> {
                if ("GET".equals(method)) {
                    send(res, 200, admin.getTerm(), head);
                    return;
                }
                JsonObject p = body(req);
                keys(p, "name", "weeks", "creditLimit", "selectionStart", "selectionEnd");
                Term updated = admin.adminUpdateTerm(
                        string(p, "name", 100).trim(), integer(p, "weeks"), integer(p, "creditLimit"),
                        longVal(p, "selectionStart"), longVal(p, "selectionEnd"));
                audit.detail = "更新学期规则：" + updated.name();
                send(res, 200, updated, false);
            }
            case ADMIN_LOGS -> {
                String limitStr = parameter(req, "limit", 10);
                int limit = 100;
                if (!limitStr.isEmpty()) {
                    try { limit = Integer.parseInt(limitStr); } catch (NumberFormatException e) { bad("limit 必须为整数。"); }
                }
                List<OperationLog> logs = admin.adminSearchLogs(
                        parameter(req, "operator", 80), parameter(req, "action", 80),
                        parameter(req, "method", 10), parameter(req, "result", 20), limit);
                send(res, 200, Map.of("items", logs), head);
            }
            default -> throw new IllegalStateException("路由与控制器不匹配");
        }
    }
}
