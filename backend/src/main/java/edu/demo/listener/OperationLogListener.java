package edu.demo.listener;

import edu.demo.dao.OperationLogDao;
import edu.demo.dao.jdbc.JdbcOperationLogDao;
import edu.demo.filter.ResponseStatusFilter;
import edu.demo.model.Models.OperationLog;
import edu.demo.model.Models.User;
import edu.demo.util.Database;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.servlet.ServletContext;
import javax.servlet.ServletRequestEvent;
import javax.servlet.ServletRequestListener;
import javax.servlet.http.HttpServletRequest;

/** Tomcat 为每个请求调用两次。由同一份记录生成课堂用的文本和教务端的查询结果。 */
public final class OperationLogListener implements ServletRequestListener {
    private static final String START = OperationLogListener.class.getName() + ".start";
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}|]");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final OperationLogDao logs = new JdbcOperationLogDao();
    private final Path file = Path.of(System.getProperty("student.logDir",
            Path.of(System.getProperty("catalina.base", "."), "logs").toString()), "operation.log");

    // 监听器由多个线程共用。开始时间放在各自的 request 中，不会串到另一位同学的请求。
    private record Start(long time, long nanos, String action) { }

    @Override
    public void requestInitialized(ServletRequestEvent event) {
        if (!(event.getServletRequest() instanceof HttpServletRequest req)) return;
        String action = BusinessOperation.identify(req.getMethod(), req.getServletPath());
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
        int status = req.getAttribute(ResponseStatusFilter.STATUS) instanceof Integer code ? code : 500;
        // 管理员查看日志时不制造新的查询记录，但无权访问仍要留下记录。
        if ("/api/admin/logs".equals(req.getServletPath()) && status < 400) return;

        OperationLog log = recordOf(req, start, status, elapsed);
        // 文件与数据库分别写入，日志异常不得把已经成功的选课变成失败。
        try {
            append(log);
        } catch (IOException | SecurityException e) {
            context.log("无法追加操作日志，请检查目录及写入权限 " + file, e);
        }
        try {
            Database db = (Database) context.getAttribute("database");
            db.write(c -> { logs.insert(c, log); return null; });
        } catch (SQLException | RuntimeException e) {
            context.log("无法写入教务操作日志表", e);
        }
    }

    private static OperationLog recordOf(HttpServletRequest req, Start start, int status, long elapsed) {
        // 在结束时读取原有登录及认证流程确认过的身份。登录刚开始时还不知道学生是谁。
        User user = (User) req.getAttribute("audit.operator");
        String action = start.action();
        if ("用户登录".equals(action) && status >= 400) action = "登录失败";
        else if (status == 401) action = "未登录拦截";
        else if (status == 403) action = "访问被拒绝";
        String result = status < 400 ? "SUCCESS" : (status == 401 || status == 403 ? "DENIED" : "FAILED");
        String detail = (String) req.getAttribute("audit.detail");
        if (detail == null || detail.isBlank()) detail = action;
        return new OperationLog(0, start.time(),
                user == null ? "ANONYMOUS" : clean(user.id(), 20),
                user == null ? "未登录访客" : clean(user.name(), 80),
                user == null ? "GUEST" : clean(user.role(), 20),
                action, clean(req.getMethod(), 10), clean(BusinessOperation.address(req), 255),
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
