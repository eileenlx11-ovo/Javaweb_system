package edu.demo.controller;

import edu.demo.model.OperationLog;
import edu.demo.model.User;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequestEvent;
import jakarta.servlet.ServletRequestListener;
import jakarta.servlet.http.HttpServletRequest;

/** Tomcat 为每个请求调用两次。由同一份记录生成课堂用的文本和教务端的查询结果。 */
public final class OperationLogListener implements ServletRequestListener {
    private static final String START = OperationLogListener.class.getName() + ".start";
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}|]");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private static Path logFile() {
        String dir = System.getenv("COURSE_LOG_DIR");
        if (dir == null || dir.isBlank()) dir = System.getProperty("student.logDir");
        if (dir == null || dir.isBlank()) dir = Path.of(System.getProperty("catalina.base", "."), "logs").toString();
        return Path.of(dir, "operation.log");
    }

    // 监听器由多个线程共用。开始时间放在各自的 request 中，不会串到另一位同学的请求。
    private record Start(long time, long nanos, String action) { }

    @Override
    public void requestInitialized(ServletRequestEvent event) {
        if (!(event.getServletRequest() instanceof HttpServletRequest req)) return;
        String action = RouteRegistry.identify(req.getMethod(), RouteRegistry.normalizedPath(req));
        if (action != null) {
            req.setAttribute(START, new Start(System.currentTimeMillis(), System.nanoTime(), action));
        }
    }

    @Override
    public void requestDestroyed(ServletRequestEvent event) {
        if (!(event.getServletRequest() instanceof HttpServletRequest req)
                || !(req.getAttribute(START) instanceof Start start)) return;
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start.nanos());
        ServletContext context = event.getServletContext();
        int status = AuditContext.of(req).status;
        // 管理员查看日志时不制造新的查询记录，但无权访问仍要留下记录。
        var matched = RouteRegistry.match(RouteRegistry.normalizedPath(req));
        if (status < 400 && matched != null && matched.route() == RouteRegistry.ADMIN_LOGS) return;

        OperationLog log = recordOf(req, start, status, elapsed);
        // 文件与数据库分别写入，日志异常不得把已经成功的选课变成失败。
        try {
            append(log);
        } catch (IOException | RuntimeException e) {
            context.log("无法追加操作日志，请检查目录及写入权限", e);
        }
        try {
            AppContext.services(context).admin().recordOperation(log);
        } catch (RuntimeException e) {
            context.log("无法写入教务操作日志表", e);
        }
    }

    private static OperationLog recordOf(HttpServletRequest req, Start start, int status, long elapsed) {
        // 在结束时读取原有登录及认证流程确认过的身份。登录刚开始时还不知道学生是谁。
        User user = AuditContext.of(req).operator;
        String action = start.action();
        if ("用户登录".equals(action) && status >= 400) action = "登录失败";
        else if (status == 401) action = "未登录拦截";
        else if (status == 403) action = "访问被拒绝";
        String result = status < 400 ? "SUCCESS" : (status == 401 || status == 403 ? "DENIED" : "FAILED");
        String detail = AuditContext.of(req).detail;
        if (detail == null || detail.isBlank()) detail = action;
        return new OperationLog(0, start.time(),
                user == null ? "ANONYMOUS" : clean(user.id(), 20),
                user == null ? "未登录访客" : clean(user.name(), 80),
                user == null ? "GUEST" : clean(user.role(), 20),
                action, clean(req.getMethod(), 10), clean(RouteRegistry.address(req), 255),
                clean(req.getRemoteAddr(), 64), status, result, elapsed, clean(detail, 500));
    }

    // 每个请求只追加一整行。先前内容在重启和重新部署后仍然保留。
    private synchronized void append(OperationLog log) throws IOException {
        String who = "GUEST".equals(log.operatorRole()) ? log.operatorName()
                : log.operatorName() + " (" + log.operatorId() + ")";
        String line = String.join(" | ", TIME.format(Instant.ofEpochMilli(log.createdAt())),
                who, log.clientIp(), log.httpMethod() + " " + log.requestUri(),
                "HTTP " + log.statusCode(), log.durationMs() + "ms", log.action());
        if (!log.detail().equals(log.action())) line += " | " + log.detail();
        Path file = logFile();
        Files.createDirectories(file.getParent());
        Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    // 清除换行和字段分隔符，避免一个输入在文本日志中变成多条操作。
    private static String clean(String text, int max) {
        String value = CONTROL.matcher(text).replaceAll(" ");
        if (value.length() <= max) return value;
        return value.substring(0, Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max);
    }
}
