package edu.demo.filter;

import java.io.IOException;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;

/** 请求监听器收不到 response。这里只把最终状态码传给它，不计时、不写日志。 */
public final class ResponseStatusFilter implements Filter {
    public static final String STATUS = "audit.httpStatus";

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
            request.setAttribute(STATUS, status);
        }
    }
}
