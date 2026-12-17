package edu.demo.filter;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** 跨域与安全响应头过滤器。 */
public final class CorsFilter implements Filter {
    private static final Gson JSON = new Gson();
    private Set<String> origins;

    @Override
    public void init(FilterConfig filterConfig) {
        String raw = System.getProperty("student.origins", "http://localhost:18081,http://127.0.0.1:18081");
        origins = new HashSet<>(Arrays.asList(raw.split(",")));
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;

        req.setCharacterEncoding("UTF-8");
        res.setCharacterEncoding("UTF-8");
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Vary", "Origin");

        String origin = req.getHeader("Origin");
        if (origin != null) {
            if (!origins.contains(origin)) {
                res.setStatus(403);
                res.setContentType("application/json;charset=UTF-8");
                res.getWriter().write(JSON.toJson(Map.of("error", Map.of(
                        "status", 403,
                        "code", "origin_forbidden",
                        "message", "此页面地址未获允许，请使用系统入口访问。"
                ))));
                return;
            }
            res.setHeader("Access-Control-Allow-Origin", origin);
            res.setHeader("Access-Control-Allow-Credentials", "true");
            res.setHeader("Access-Control-Expose-Headers", "ETag, Location, Allow");
        }

        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) {
            String allow = "GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS";
            res.setHeader("Allow", allow);
            res.setHeader("Access-Control-Allow-Methods", allow);
            res.setHeader("Access-Control-Allow-Headers", "Content-Type, X-CSRF-Token, If-Match");
            res.setHeader("Access-Control-Max-Age", "600");
            res.setStatus(204);
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    public void destroy() { }
}
