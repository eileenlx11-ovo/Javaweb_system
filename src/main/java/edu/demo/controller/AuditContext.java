package edu.demo.controller;

import edu.demo.model.User;
import jakarta.servlet.ServletRequest;

/** 每次请求独有，包含过滤器拦截和登录成功前后才能确定的信息。 */
final class AuditContext {
    private static final String KEY = AuditContext.class.getName();
    int status = 500;
    User operator;
    String detail;

    static AuditContext of(ServletRequest request) {
        if (request.getAttribute(KEY) instanceof AuditContext audit) return audit;
        var audit = new AuditContext();
        request.setAttribute(KEY, audit);
        return audit;
    }
}
