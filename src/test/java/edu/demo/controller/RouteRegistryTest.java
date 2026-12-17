package edu.demo.controller;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.*;

class RouteRegistryTest {
    @Test void pathMappingUsesBothParts() {
        for (String[] pair : new String[][]{{"/api","/courses"},{"/api/enrollments/123",null},{null,"/api"},{null,null}}) {
            var req = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{HttpServletRequest.class}, (p, m, a) -> switch (m.getName()) {
                        case "getServletPath" -> pair[0];
                        case "getPathInfo" -> pair[1];
                        default -> throw new AssertionError(m);
                    });
            assertEquals(Objects.toString(pair[0],"") + Objects.toString(pair[1],""), RouteRegistry.normalizedPath(req));
        }
    }

    @Test void pollingAndStaticFilesAreSilent() {
        for (String path : List.of("/api","/api/","/api/health","/api/public/portal","/api/session",
                "/api/notifications","/index.html","/app.js")) assertNull(RouteRegistry.identify("GET",path));
        assertNull(RouteRegistry.identify("HEAD","/api/courses"));
        assertNull(RouteRegistry.identify("OPTIONS","/api/session"));
        assertNull(RouteRegistry.identify("GET","/api/courses/1/more"));
    }

    @Test void actionNames() {
        assertEquals("用户登录", RouteRegistry.identify("POST", "/api/session"));
        assertEquals("退出登录", RouteRegistry.identify("DELETE", "/api/session"));
        assertEquals("修改个人密码", RouteRegistry.identify("PUT", "/api/account/password"));
        assertEquals("标记通知已读", RouteRegistry.identify("PATCH", "/api/notifications"));
        assertEquals("标记通知已读", RouteRegistry.identify("PATCH", "/api/notifications/A123"));
        assertEquals("查询课程", RouteRegistry.identify("GET", "/api/courses"));
        assertEquals("查看课程详情", RouteRegistry.identify("GET", "/api/courses/A123"));
        assertEquals("查询替代课程", RouteRegistry.identify("GET", "/api/courses/A123/alternatives"));
        assertEquals("查看培养方案", RouteRegistry.identify("GET", "/api/study-plan"));
        assertEquals("查询已选课程", RouteRegistry.identify("GET", "/api/enrollments"));
        assertEquals("查询已选课程", RouteRegistry.identify("GET", "/api/enrollments/A123"));
        assertEquals("学生选课", RouteRegistry.identify("POST", "/api/enrollments"));
        assertEquals("学生换课", RouteRegistry.identify("PUT", "/api/enrollments/A123"));
        assertEquals("学生退课", RouteRegistry.identify("DELETE", "/api/enrollments/A123"));
        assertEquals("清空已选课程", RouteRegistry.identify("DELETE", "/api/enrollments"));
        assertEquals("更新收藏/预选/提醒", RouteRegistry.identify("POST", "/api/favorites"));
        assertEquals("取消收藏", RouteRegistry.identify("DELETE", "/api/favorites/A123"));
        assertEquals("加入候补选课", RouteRegistry.identify("POST", "/api/waitlist"));
        assertEquals("退出候补选课", RouteRegistry.identify("DELETE", "/api/waitlist/A123"));
        assertEquals("查询授课班级", RouteRegistry.identify("GET", "/api/teacher/courses"));
        assertEquals("查询选课名单", RouteRegistry.identify("GET", "/api/teacher/courses/A123/students"));
        assertEquals("查询选课名单", RouteRegistry.identify("GET", "/api/admin/courses/A123/students"));
        assertEquals("教师申请扩容", RouteRegistry.identify("POST", "/api/teacher/capacity-requests"));
        assertEquals("教师更新教学说明", RouteRegistry.identify("PUT", "/api/teacher/courses/A123/teaching-info"));
        assertEquals("教师发布课程公告", RouteRegistry.identify("POST", "/api/teacher/courses/A123/announcements"));
        assertEquals("查看教务概览", RouteRegistry.identify("GET", "/api/admin/stats"));
        assertEquals("查询操作日志", RouteRegistry.identify("GET", "/api/admin/logs"));
        assertEquals("查询账号", RouteRegistry.identify("GET", "/api/admin/users"));
        assertEquals("管理员新增账号", RouteRegistry.identify("POST", "/api/admin/users"));
        assertEquals("管理员修改账号", RouteRegistry.identify("PUT", "/api/admin/users/A123"));
        assertEquals("管理员启停账号", RouteRegistry.identify("PATCH", "/api/admin/users/A123/status"));
        assertEquals("教务查询课程", RouteRegistry.identify("GET", "/api/admin/courses"));
        assertEquals("管理员新增课程", RouteRegistry.identify("POST", "/api/admin/courses"));
        assertEquals("管理员修改课程", RouteRegistry.identify("PUT", "/api/admin/courses/A123"));
        assertEquals("管理员删除课程", RouteRegistry.identify("DELETE", "/api/admin/courses/A123"));
        assertEquals("查询扩容申请", RouteRegistry.identify("GET", "/api/admin/capacity-requests"));
        assertEquals("管理员审批扩容", RouteRegistry.identify("PATCH", "/api/admin/capacity-requests/A123"));
        assertEquals("查询选课批次", RouteRegistry.identify("GET", "/api/admin/batches"));
        assertEquals("管理员维护选课批次", RouteRegistry.identify("POST", "/api/admin/batches"));
        assertEquals("管理员维护选课批次", RouteRegistry.identify("PUT", "/api/admin/batches/A123"));
        assertEquals("管理员维护选课批次", RouteRegistry.identify("DELETE", "/api/admin/batches/A123"));
        assertEquals("教务手工补选", RouteRegistry.identify("POST", "/api/admin/enrollments"));
        assertEquals("教务手工退课", RouteRegistry.identify("DELETE", "/api/admin/enrollments/A123"));
        assertEquals("管理员批量导入", RouteRegistry.identify("POST", "/api/admin/user-imports"));
        assertEquals("管理员批量导入", RouteRegistry.identify("POST", "/api/admin/course-imports"));
        assertEquals("查询学期", RouteRegistry.identify("GET", "/api/admin/term"));
        assertEquals("设置学期与选课时间", RouteRegistry.identify("PUT", "/api/admin/term"));
    }
}
