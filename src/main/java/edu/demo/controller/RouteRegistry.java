package edu.demo.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.regex.Pattern;

/** 路径、方法、角色与日志名称只声明一次。空名称表示静默请求。 */
public enum RouteRegistry {
    ROOT("/api", Area.SESSION, Access.PUBLIC, "GET", ""),
    HEALTH("/api/health", Area.SESSION, Access.PUBLIC, "GET", ""),
    PUBLIC_PORTAL("/api/public/portal", Area.SESSION, Access.PUBLIC, "GET", ""),
    SESSION("/api/session", Area.SESSION, Access.USER, "GET", "", "POST", "用户登录", "DELETE", "退出登录"),
    ACCOUNT_PASSWORD("/api/account/password", Area.SESSION, Access.USER, "PUT", "修改个人密码"),
    NOTIFICATIONS("/api/notifications", Area.SESSION, Access.USER, "GET", "", "PATCH", "标记通知已读"),
    NOTIFICATIONS_ITEM("/api/notifications/{id}", Area.SESSION, Access.USER, "PATCH", "标记通知已读"),
    COURSES("/api/courses", Area.STUDENT, Access.USER, "GET", "查询课程"),
    COURSES_ITEM("/api/courses/{id}", Area.STUDENT, Access.USER, "GET", "查看课程详情"),
    COURSES_ITEM_ALTERNATIVES("/api/courses/{id}/alternatives", Area.STUDENT, Access.USER, "GET", "查询替代课程"),
    STUDY_PLAN("/api/study-plan", Area.STUDENT, Access.STUDENT, "GET", "查看培养方案"),
    ENROLLMENTS("/api/enrollments", Area.STUDENT, Access.STUDENT, "GET", "查询已选课程", "POST", "学生选课", "DELETE", "清空已选课程"),
    ENROLLMENTS_ITEM("/api/enrollments/{id}", Area.STUDENT, Access.STUDENT, "GET", "查询已选课程", "PUT", "学生换课", "DELETE", "学生退课"),
    FAVORITES("/api/favorites", Area.STUDENT, Access.STUDENT, "POST", "更新收藏/预选/提醒"),
    FAVORITES_ITEM("/api/favorites/{id}", Area.STUDENT, Access.STUDENT, "DELETE", "取消收藏"),
    WAITLIST("/api/waitlist", Area.STUDENT, Access.STUDENT, "POST", "加入候补选课"),
    WAITLIST_ITEM("/api/waitlist/{id}", Area.STUDENT, Access.STUDENT, "DELETE", "退出候补选课"),
    TEACHER_COURSES("/api/teacher/courses", Area.TEACHER, Access.TEACHER, "GET", "查询授课班级"),
    TEACHER_COURSES_ITEM_STUDENTS("/api/teacher/courses/{id}/students", Area.TEACHER, Access.TEACHER, "GET", "查询选课名单"),
    ADMIN_COURSES_ITEM_STUDENTS("/api/admin/courses/{id}/students", Area.ADMIN, Access.ADMIN, "GET", "查询选课名单"),
    TEACHER_CAPACITY_REQUESTS("/api/teacher/capacity-requests", Area.TEACHER, Access.TEACHER, "POST", "教师申请扩容"),
    TEACHER_COURSES_ITEM_TEACHING_INFO("/api/teacher/courses/{id}/teaching-info", Area.TEACHER, Access.TEACHER, "PUT", "教师更新教学说明"),
    TEACHER_COURSES_ITEM_ANNOUNCEMENTS("/api/teacher/courses/{id}/announcements", Area.TEACHER, Access.TEACHER, "POST", "教师发布课程公告"),
    ADMIN_STATS("/api/admin/stats", Area.ADMIN, Access.ADMIN, "GET", "查看教务概览"),
    ADMIN_LOGS("/api/admin/logs", Area.ADMIN, Access.ADMIN, "GET", "查询操作日志"),
    ADMIN_USERS("/api/admin/users", Area.ADMIN, Access.ADMIN, "GET", "查询账号", "POST", "管理员新增账号"),
    ADMIN_USERS_ITEM("/api/admin/users/{id}", Area.ADMIN, Access.ADMIN, "PUT", "管理员修改账号"),
    ADMIN_USERS_ITEM_STATUS("/api/admin/users/{id}/status", Area.ADMIN, Access.ADMIN, "PATCH", "管理员启停账号"),
    ADMIN_COURSES("/api/admin/courses", Area.ADMIN, Access.ADMIN, "GET", "教务查询课程", "POST", "管理员新增课程"),
    ADMIN_COURSES_ITEM("/api/admin/courses/{id}", Area.ADMIN, Access.ADMIN, "PUT", "管理员修改课程", "DELETE", "管理员删除课程"),
    ADMIN_CAPACITY_REQUESTS("/api/admin/capacity-requests", Area.ADMIN, Access.ADMIN, "GET", "查询扩容申请"),
    ADMIN_CAPACITY_REQUESTS_ITEM("/api/admin/capacity-requests/{id}", Area.ADMIN, Access.ADMIN, "PATCH", "管理员审批扩容"),
    ADMIN_BATCHES("/api/admin/batches", Area.ADMIN, Access.ADMIN, "GET", "查询选课批次", "POST", "管理员维护选课批次"),
    ADMIN_BATCHES_ITEM("/api/admin/batches/{id}", Area.ADMIN, Access.ADMIN, "PUT", "管理员维护选课批次", "DELETE", "管理员维护选课批次"),
    ADMIN_ENROLLMENTS("/api/admin/enrollments", Area.ADMIN, Access.ADMIN, "POST", "教务手工补选"),
    ADMIN_ENROLLMENTS_ITEM("/api/admin/enrollments/{id}", Area.ADMIN, Access.ADMIN, "DELETE", "教务手工退课"),
    ADMIN_USER_IMPORTS("/api/admin/user-imports", Area.ADMIN, Access.ADMIN, "POST", "管理员批量导入"),
    ADMIN_COURSE_IMPORTS("/api/admin/course-imports", Area.ADMIN, Access.ADMIN, "POST", "管理员批量导入"),
    ADMIN_TERM("/api/admin/term", Area.ADMIN, Access.ADMIN, "GET", "查询学期", "PUT", "设置学期与选课时间");

    enum Area { SESSION, STUDENT, TEACHER, ADMIN }
    enum Access { PUBLIC, USER, STUDENT, TEACHER, ADMIN }
    record Match(RouteRegistry route, String id) {}

    final Area area;
    private final Access access;
    private final Pattern path;
    private final Map<String,String> actions = new LinkedHashMap<>();

    RouteRegistry(String template, Area area, Access access, String... methods) {
        this.area = area;
        this.access = access;
        path = Pattern.compile(template.equals("/api") ? "/api/?" : template.replace("{id}", "([^/]+)"));
        for (int i = 0; i < methods.length; i += 2) {
            actions.put(methods[i], methods[i + 1]);
            if ("GET".equals(methods[i])) actions.put("HEAD", "");
        }
        actions.put("OPTIONS", "");
    }

    public static String normalizedPath(HttpServletRequest req) {
        String servletPath = req.getServletPath();
        String pathInfo = req.getPathInfo();
        return (servletPath == null ? "" : servletPath) + (pathInfo == null ? "" : pathInfo);
    }

    static Match match(String path) {
        if (path == null || !path.startsWith("/api")) return null;
        for (RouteRegistry route : values()) {
            var matcher = route.path.matcher(path);
            if (matcher.matches()) return new Match(route, matcher.groupCount() == 0 ? null : matcher.group(1));
        }
        return null;
    }

    static Access access(Match match, String method, String path) {
        if (match == null) {
            if (path.equals("/api/admin") || path.startsWith("/api/admin/")) return Access.ADMIN;
            if (path.equals("/api/teacher") || path.startsWith("/api/teacher/")) return Access.TEACHER;
            return Access.USER;
        }
        return match.route == SESSION && "POST".equals(method) ? Access.PUBLIC : match.route.access;
    }

    boolean allows(String method) { return actions.containsKey(method); }
    String allowHeader() { return String.join(", ", actions.keySet()); }

    public static String identify(String method, String path) {
        Match match = match(path);
        if (match == null) return null;
        String name = match.route.actions.get(method);
        return name == null || name.isEmpty() ? null : name;
    }

    static String address(HttpServletRequest req) {
        String path = normalizedPath(req);
        // 不读取登录或选课正文，不复制 Cookie、令牌或整串查询参数。
        if (!"GET".equals(req.getMethod())) return path;
        Match match = match(path);
        if (match == null) return path;
        String[] keys = switch (match.route()) {
            case COURSES -> new String[]{"q", "scope", "state", "category", "replacement", "hideCompleted"};
            case ADMIN_COURSES -> new String[]{"q"};
            case ADMIN_USERS -> new String[]{"q", "role", "status"};
            case ADMIN_CAPACITY_REQUESTS -> new String[]{"status"};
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
