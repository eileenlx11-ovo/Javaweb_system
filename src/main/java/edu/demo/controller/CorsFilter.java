package edu.demo.controller;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 跨域与安全响应头过滤器。 */
public final class CorsFilter implements Filter {
    private Set<String> origins;

    @Override
    public void init(FilterConfig filterConfig) {
        String raw = System.getenv("COURSE_ALLOWED_ORIGINS");
        if (raw == null || raw.isBlank()) raw = System.getProperty("student.origins", "");
        origins = new HashSet<>();
        Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(origins::add);
    }

    static boolean sameOrigin(HttpServletRequest req, String origin) {
        int port = req.getServerPort();
        String scheme = req.getScheme();
        String host = req.getServerName();
        if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
        String base = scheme + "://" + host;
        boolean standard = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        return (base + ":" + port).equalsIgnoreCase(origin) || (standard && base.equalsIgnoreCase(origin));
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;

        req.setCharacterEncoding("UTF-8");
        res.setCharacterEncoding("UTF-8");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        String path = RouteRegistry.normalizedPath(req);
        if (!path.equals("/api") && !path.startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }
        res.setHeader("Cache-Control", "no-store");
        res.addHeader("Vary", "Origin");

        String origin = req.getHeader("Origin");
        if (origin != null) {
            if (!sameOrigin(req, origin) && !origins.contains(origin)) {
                HttpJson.error(res, 403, "origin_forbidden", "此页面地址未获允许，请使用系统入口访问。");
                return;
            }
            res.setHeader("Access-Control-Allow-Origin", origin);
            res.setHeader("Access-Control-Allow-Credentials", "true");
            res.setHeader("Access-Control-Expose-Headers", "ETag, Location, Allow, X-Password-Min-Length");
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
