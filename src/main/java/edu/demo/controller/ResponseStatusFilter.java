package edu.demo.controller;

import java.io.IOException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;

/** 请求监听器收不到 response。这里只把最终状态码传给它，不计时、不写日志。 */
public final class ResponseStatusFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            // 在认证过滤器之前进入，因此未登录被拦截时也能拿到 401。
            chain.doFilter(request, response);
            status = ((HttpServletResponse) response).getStatus();
        } finally {
            // 未被业务层处理的异常继续交给 Tomcat，不能误记为 200。
            AuditContext.of(request).status = status;
        }
    }
}
