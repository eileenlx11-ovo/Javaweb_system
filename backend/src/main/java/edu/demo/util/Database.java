package edu.demo.util;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import org.h2.jdbcx.JdbcConnectionPool;
import org.h2.tools.RunScript;

/** 数据库连接池与事务边界管理器（通过 ServletContextListener 随 Tomcat 启停）。 */
public final class Database implements ServletContextListener {
    public static final int CURRENT_SCHEMA_VERSION = 5;
    // 仅云端构建包含这个标志。公网服务不允许自动创建演示库或直接接入未处理的课堂库。
    public static final boolean SERVER_BUILD = Database.class.getResource("/server-build") != null;
    private JdbcConnectionPool pool;

    public Database() { }

    public Database(Path file) throws Exception {
        open(file, false);
    }

    private void open(Path file, boolean requireProvisioned) throws Exception {
        file = file.toAbsolutePath().normalize();
        Files.createDirectories(file.getParent());
        pool = JdbcConnectionPool.create(
                "jdbc:h2:file:" + file.toString().replace('\\', '/')
                        + ";DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000" + (requireProvisioned ? ";IFEXISTS=TRUE" : ""),
                "sa",
                ""
        );
        pool.setMaxConnections(16);
        try (Connection c = pool.getConnection()) {
            c.setAutoCommit(false);
            boolean hasVersion = LegacyMigration.tableExists(c, "SCHEMA_VERSION");
            long version = hasVersion ? scalar(c, "SELECT COALESCE(MAX(version), 0) FROM schema_version") : 0;
            if (requireProvisioned && (version == 0 || !LegacyMigration.tableExists(c, "SERVER_SETUP")
                    || scalar(c, "SELECT COUNT(*) FROM server_setup WHERE ready=TRUE") != 1)) {
                throw new SQLException("请先离线初始化服务器数据库，或导入已备份的数据副本。");
            }
            if (version < 0 || version > CURRENT_SCHEMA_VERSION) {
                throw new SQLException("无法打开数据库版本 " + version + "，请使用对应版本的程序。");
            }
            if (version == 1) LegacyMigration.prepare(c, file);
            if (version == 0) LegacyMigration.requireEmptyDatabase(c);
            if (version >= 2 && version < CURRENT_SCHEMA_VERSION) {
                String suffix = version == 4 ? ".before-v5.zip" : ".before-v4.zip";
                Path backup = file.resolveSibling(file.getFileName() + suffix);
                if (Files.notExists(backup)) {
                    Path temporary = Files.createTempFile(file.getParent(), "course-backup-", ".zip");
                    try {
                        exec(c, "BACKUP TO ?", temporary.toString());
                        Files.move(temporary, backup);
                    } finally { Files.deleteIfExists(temporary); }
                }
            }
            if (version == 1 || version == 2) upgradeV2ToV3Columns(c);
            if (LegacyMigration.tableExists(c, "STUDY_PLANS") && version < 4)
                exec(c, "ALTER TABLE study_plans ADD COLUMN IF NOT EXISTS module VARCHAR(40) DEFAULT '专业教育' NOT NULL");
            script(c, "/db/schema.sql");
            c.setAutoCommit(false);
            try {
                if (version == 0) script(c, "/db/seed.sql");
                if (version == 1) LegacyMigration.complete(c, file);
                if (version == 2) seedV3DefaultsIfEmpty(c);
                if (version < CURRENT_SCHEMA_VERSION) {
                    boolean demo = version == 0 || (version == 3 && scalar(c,
                            "SELECT COUNT(*) FROM courses WHERE id IN ('C001','C009') AND course_group='CS-WEB'") > 0
                            && scalar(c, "SELECT COUNT(*) FROM study_plans WHERE id='SP01' AND major='软件工程'") > 0);
                    if (demo) {
                        AcademicCalendar.install(c, version == 0);
                        script(c, "/db/academic-demo.sql");
                    }
                    script(c, "/db/draft-upgrade.sql");
                    exec(c, "MERGE INTO schema_version(version) KEY(version) VALUES(?)", CURRENT_SCHEMA_VERSION);
                }
                c.commit();
            } catch (Exception e) {
                c.rollback();
                throw e;
            }
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    private static void upgradeV2ToV3Columns(Connection c) throws SQLException {
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS grade INT NOT NULL DEFAULT 2024");
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS major VARCHAR(80) NOT NULL DEFAULT ''");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS course_group VARCHAR(40) NOT NULL DEFAULT ''");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS min_students INT NOT NULL DEFAULT 5");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS grading_policy VARCHAR(200) NOT NULL DEFAULT '平时成绩 40% + 期末考核 60%'");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS textbook VARCHAR(200) NOT NULL DEFAULT ''");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS contact_info VARCHAR(200) NOT NULL DEFAULT ''");
        if (LegacyMigration.tableExists(c, "FAVORITES")) exec(c, "ALTER TABLE favorites ADD COLUMN IF NOT EXISTS in_plan BOOLEAN NOT NULL DEFAULT FALSE");
        if (LegacyMigration.tableExists(c, "FAVORITES")) exec(c, "ALTER TABLE favorites ADD COLUMN IF NOT EXISTS watch_seat BOOLEAN NOT NULL DEFAULT FALSE");
        c.commit();
    }

    private static void seedV3DefaultsIfEmpty(Connection c) throws SQLException {
        if (scalar(c, "SELECT COUNT(*) FROM selection_batches") == 0) {
            exec(c, "INSERT INTO selection_batches(id, name, target_grade, target_major, start_time, end_time) VALUES"
                    + "('B001','全校统一选课批次',0,'',1767225600000,1830297599000)");
        }
    }

    private void script(Connection c, String name) throws Exception {
        InputStream stream = Database.class.getResourceAsStream(name);
        if (stream == null) throw new IllegalStateException("缺少数据库脚本 " + name);
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            RunScript.execute(c, reader);
        }
    }

    @Override
    public void contextInitialized(ServletContextEvent event) {
        String path = System.getProperty("student.database");
        try {
            if (path == null || path.isBlank()) {
                Path config = Path.of(System.getProperty("catalina.base"), "conf", "student-database.txt");
                path = Files.readString(config, StandardCharsets.UTF_8).strip();
                if (path.isEmpty()) throw new IllegalStateException("数据库配置路径为空");
            }
            open(Path.of(path), SERVER_BUILD);
            event.getServletContext().setAttribute("database", this);
        } catch (Exception e) {
            throw new IllegalStateException("数据库初始化失败，请检查文件权限与服务日志", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        close();
    }

    public void close() {
        if (pool != null) pool.dispose();
    }

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    @FunctionalInterface
    public interface Row<T> {
        T read(ResultSet r) throws SQLException;
    }

    public <T> T read(Work<T> work) throws SQLException {
        return transact(work, false);
    }

    public <T> T write(Work<T> work) throws SQLException {
        return transact(work, true);
    }

    private <T> T transact(Work<T> work, boolean write) throws SQLException {
        try (Connection c = pool.getConnection()) {
            c.setTransactionIsolation(write ? Connection.TRANSACTION_READ_COMMITTED : Connection.TRANSACTION_SERIALIZABLE);
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException ignored) { }
                throw e;
            }
        }
    }

    private static PreparedStatement prepare(Connection c, String sql, Object... args) throws SQLException {
        PreparedStatement s = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) {
            s.setObject(i + 1, args[i]);
        }
        return s;
    }

    public static int exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement s = prepare(c, sql, args)) {
            return s.executeUpdate();
        }
    }

    public static <T> List<T> rows(Connection c, String sql, Row<T> mapper, Object... args) throws SQLException {
        try (PreparedStatement s = prepare(c, sql, args); ResultSet r = s.executeQuery()) {
            List<T> result = new ArrayList<>();
            while (r.next()) {
                result.add(mapper.read(r));
            }
            return result;
        }
    }

    public static <T> T one(Connection c, String sql, Row<T> mapper, Object... args) throws SQLException {
        List<T> result = rows(c, sql, mapper, args);
        return result.isEmpty() ? null : result.get(0);
    }

    public static long scalar(Connection c, String sql, Object... args) throws SQLException {
        Long result = one(c, sql, r -> r.getLong(1), args);
        return result == null ? 0 : result;
    }
}
