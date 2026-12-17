package edu.demo.listener;

import java.util.StringJoiner;
import java.util.regex.Pattern;
import javax.servlet.http.HttpServletRequest;

/** 只记录系统的业务接口。探活、静态文件、预检、首页日程和自动轮询都不进入操作日志。 */
final class BusinessOperation {
    private static final Pattern ITEM_PATH = Pattern.compile(
            "^(/api/(?:(?:admin|teacher)/)?(?:courses|enrollments|users|batches|capacity-requests|favorites|waitlist|notifications))/[^/]+");

    private BusinessOperation() { }

    static String identify(String method, String path) {
        if (path == null || !path.startsWith("/api/")) return null;
        // 将教学班号、选课记录号等动态路径段归类，写日志时仍使用实际地址。
        String route = ITEM_PATH.matcher(path).replaceFirst("$1/{id}");
        return switch (method + " " + route) {
            case "POST /api/session" -> "用户登录";
            case "DELETE /api/session" -> "退出登录";
            case "PUT /api/account/password" -> "修改个人密码";
            case "PATCH /api/notifications", "PATCH /api/notifications/{id}" -> "标记通知已读";

            case "GET /api/courses" -> "查询课程";
            case "GET /api/courses/{id}" -> "查看课程详情";
            case "GET /api/courses/{id}/alternatives" -> "查询替代课程";
            case "GET /api/study-plan" -> "查看培养方案";
            case "GET /api/enrollments", "GET /api/enrollments/{id}" -> "查询已选课程";
            case "POST /api/enrollments" -> "学生选课";
            case "PUT /api/enrollments/{id}" -> "学生换课";
            case "DELETE /api/enrollments/{id}" -> "学生退课";
            case "DELETE /api/enrollments" -> "清空已选课程";
            case "POST /api/favorites" -> "更新收藏/预选/提醒";
            case "DELETE /api/favorites/{id}" -> "取消收藏";
            case "POST /api/waitlist" -> "加入候补选课";
            case "DELETE /api/waitlist/{id}" -> "退出候补选课";

            case "GET /api/teacher/courses" -> "查询授课班级";
            case "GET /api/teacher/courses/{id}/students", "GET /api/admin/courses/{id}/students" -> "查询选课名单";
            case "POST /api/teacher/capacity-requests" -> "教师申请扩容";
            case "PUT /api/teacher/courses/{id}/teaching-info" -> "教师更新教学说明";
            case "POST /api/teacher/courses/{id}/announcements" -> "教师发布课程公告";

            case "GET /api/admin/stats" -> "查看教务概览";
            case "GET /api/admin/logs" -> "查询操作日志";
            case "GET /api/admin/users" -> "查询账号";
            case "POST /api/admin/users" -> "管理员新增账号";
            case "PUT /api/admin/users/{id}" -> "管理员修改账号";
            case "PATCH /api/admin/users/{id}/status" -> "管理员启停账号";
            case "GET /api/admin/courses" -> "教务查询课程";
            case "POST /api/admin/courses" -> "管理员新增课程";
            case "PUT /api/admin/courses/{id}" -> "管理员修改课程";
            case "DELETE /api/admin/courses/{id}" -> "管理员删除课程";
            case "GET /api/admin/capacity-requests" -> "查询扩容申请";
            case "PATCH /api/admin/capacity-requests/{id}" -> "管理员审批扩容";
            case "GET /api/admin/batches" -> "查询选课批次";
            case "POST /api/admin/batches", "PUT /api/admin/batches/{id}",
                 "DELETE /api/admin/batches/{id}" -> "管理员维护选课批次";
            case "POST /api/admin/enrollments" -> "教务手工补选";
            case "DELETE /api/admin/enrollments/{id}" -> "教务手工退课";
            case "POST /api/admin/user-imports", "POST /api/admin/course-imports" -> "管理员批量导入";
            case "GET /api/admin/term" -> "查询学期";
            case "PUT /api/admin/term" -> "设置学期与选课时间";
            default -> null;
        };
    }

    static String address(HttpServletRequest req) {
        String path = req.getServletPath();
        // 不读取登录或选课正文，不复制 Cookie、令牌或整串查询参数。
        if (!"GET".equals(req.getMethod())) return path;
        String[] keys = switch (path) {
            case "/api/courses" -> new String[]{"q", "state", "category", "replacement", "hideCompleted"};
            case "/api/admin/courses" -> new String[]{"q"};
            case "/api/admin/users" -> new String[]{"q", "role", "status"};
            case "/api/admin/capacity-requests" -> new String[]{"status"};
            default -> new String[0];
        };
        StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
        for (String key : keys) {
            String value = req.getParameter(key);
            if (value == null || value.isBlank()) continue;
            // 保留可读的中文关键词，转义会改变地址含义的分隔符。
            query.add(key + "=" + value.replace("%", "%25").replace("&", "%26").replace("#", "%23"));
        }
        return path + query;
    }
}
