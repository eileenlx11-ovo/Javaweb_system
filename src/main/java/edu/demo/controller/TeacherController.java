package edu.demo.controller;

import com.google.gson.*;
import edu.demo.model.*;
import edu.demo.service.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import static edu.demo.controller.HttpJson.*;

record TeacherController(TeacherService teacher) {
    void handle(RouteRegistry.Match match, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean head = "HEAD".equals(req.getMethod());
        String method = head ? "GET" : req.getMethod();
        Identity identity = (Identity) req.getAttribute(Identity.class.getName());
        User user = identity.user();
        var audit = AuditContext.of(req);
        switch (match.route()) {
            case TEACHER_COURSES -> {
                send(res, 200, teacher.teacherCourses(user.id()), head);
            }
            case TEACHER_COURSES_ITEM_STUDENTS -> {
                String cid = match.id();
                send(res, 200, teacher.teacherCourseRoster(user.id(), cid), head);
            }
            case TEACHER_COURSES_ITEM_TEACHING_INFO -> {
                String cid = match.id();
                JsonObject p = body(req);
                keys(p, "gradingPolicy", "textbook", "contactInfo");
                Course updated = teacher.teacherUpdateTeachingInfo(user.id(), cid,
                        optString(p, "gradingPolicy", 200), optString(p, "textbook", 200), optString(p, "contactInfo", 200));
                audit.detail = "更新课程 " + cid + " 教学说明";
                send(res, 200, updated, false);
            }
            case TEACHER_COURSES_ITEM_ANNOUNCEMENTS -> {
                String cid = match.id();
                JsonObject p = body(req);
                keys(p, "title", "content");
                CourseAnnouncement ann = teacher.teacherPublishAnnouncement(user, cid,
                        string(p, "title", 120).trim(), string(p, "content", 500).trim());
                audit.detail = "发布课程 " + cid + " 公告";
                send(res, 201, ann, false);
            }
            case TEACHER_CAPACITY_REQUESTS -> {
                JsonObject p = body(req);
                keys(p, "courseId", "requestedCapacity", "requestedLocation", "reason");
                CapacityRequest cr = teacher.teacherCreateCapacityRequest(user,
                        string(p, "courseId", 20).trim(), integer(p, "requestedCapacity"),
                        optString(p, "requestedLocation", 100), string(p, "reason", 400).trim());
                String change = cr.currentCapacity() == cr.requestedCapacity() ? "换教室申请" : "扩容申请";
                audit.detail = "提交课程 " + cr.courseId() + " " + change;
                send(res, 201, cr, false);
            }
            default -> throw new IllegalStateException("路由与控制器不匹配");
        }
    }
}
