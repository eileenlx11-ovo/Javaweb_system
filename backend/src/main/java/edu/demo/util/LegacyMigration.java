package edu.demo.util;

import static edu.demo.util.Database.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/** 单角色 v1 到三角色 v2。H2 的 DDL 会自动提交，因此每个结构变更都允许重跑。 */
final class LegacyMigration {
    private LegacyMigration() { }

    static boolean tableExists(Connection c, String table) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='PUBLIC' AND table_name=?", table) != 0;
    }

    static void requireEmptyDatabase(Connection c) throws SQLException {
        // 首次建表中断时可能留下空表。已有业务数据且缺少版本号时不能覆盖。
        for (String table : rows(c, "SELECT table_name FROM information_schema.tables WHERE table_schema='PUBLIC' AND table_type='BASE TABLE'", r -> r.getString(1))) {
            if (scalar(c, "SELECT COUNT(*) FROM " + quoted(table)) != 0) {
                throw new SQLException("数据库含有数据但缺少版本号。请先核实原库，不能导入演示数据。");
            }
        }
    }

    static void prepare(Connection c, Path file) throws Exception {
        Path backup = file.resolveSibling(file.getFileName() + ".before-v2.zip");
        boolean originalLayout = tableExists(c, "STUDENTS");
        if (originalLayout && Files.exists(backup)) {
            // 同目录可能使用过另一份同名旧库。保留其备份，另存这次升级的原库。
            backup = file.resolveSibling(file.getFileName() + ".before-v2-" + java.util.UUID.randomUUID() + ".zip");
        }
        if (originalLayout) {
            Path temporary = Files.createTempFile(file.getParent(), "v1-backup-", ".zip");
            try {
                exec(c, "BACKUP TO ?", temporary.toString());
                Files.move(temporary, backup);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
        if (tableExists(c, "STUDENTS")) exec(c, "ALTER TABLE students RENAME TO users");
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS role VARCHAR(20) DEFAULT 'STUDENT' NOT NULL CHECK(role IN ('ADMIN','TEACHER','STUDENT'))");
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS status VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL CHECK(status IN ('ACTIVE','DISABLED'))");
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS department VARCHAR(80) DEFAULT '' NOT NULL");
        exec(c, "ALTER TABLE users ADD COLUMN IF NOT EXISTS created_at BIGINT DEFAULT 0 NOT NULL");
        exec(c, "ALTER TABLE terms ADD COLUMN IF NOT EXISTS selection_start BIGINT DEFAULT 0 NOT NULL");
        exec(c, "ALTER TABLE terms ADD COLUMN IF NOT EXISTS selection_end BIGINT DEFAULT 0 NOT NULL");
        renameColumn(c, "COURSES", "TEACHER", "TEACHER_NAME");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS teacher_id VARCHAR(20) REFERENCES users(id)");
        exec(c, "ALTER TABLE courses ADD COLUMN IF NOT EXISTS capacity INT DEFAULT 40 NOT NULL CHECK(capacity>0)");
        exec(c, "ALTER TABLE enrollments ADD COLUMN IF NOT EXISTS created_at BIGINT DEFAULT 0 NOT NULL");
        renameColumn(c, "REMEMBER_TOKENS", "STUDENT_ID", "USER_ID");
        renameColumn(c, "AUTH_SESSIONS", "STUDENT_ID", "USER_ID");
        cascadingReference(c, "ENROLLMENTS", "STUDENT_ID", "USERS");
        cascadingReference(c, "ENROLLMENTS", "COURSE_ID", "COURSES");
        cascadingReference(c, "REMEMBER_TOKENS", "USER_ID", "USERS");
        cascadingReference(c, "AUTH_SESSIONS", "USER_ID", "USERS");
    }

    private static String quoted(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private static void renameColumn(Connection c, String table, String oldName, String newName) throws SQLException {
        if (scalar(c, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='PUBLIC' AND table_name=? AND column_name=?", table, oldName) != 0) {
            exec(c, "ALTER TABLE " + table + " RENAME COLUMN " + oldName + " TO " + newName);
        }
    }

    private static void cascadingReference(Connection c, String table, String column, String parent) throws SQLException {
        String oldName = null;
        try (var keys = c.getMetaData().getImportedKeys(null, "PUBLIC", table)) {
            while (keys.next()) {
                if (!column.equals(keys.getString("FKCOLUMN_NAME"))) continue;
                if (keys.getShort("DELETE_RULE") == DatabaseMetaData.importedKeyCascade) return;
                oldName = keys.getString("FK_NAME");
            }
        }
        if (oldName != null) exec(c, "ALTER TABLE " + table + " DROP CONSTRAINT " + quoted(oldName));
        exec(c, "ALTER TABLE " + table + " ADD FOREIGN KEY (" + column + ") REFERENCES " + parent + "(id) ON DELETE CASCADE");
    }

    static void complete(Connection c, Path file) throws Exception {
        long now = System.currentTimeMillis();
        exec(c, "UPDATE terms SET selection_start=?, selection_end=? + CAST(weeks AS BIGINT)*604800000 WHERE selection_end=0", now, now);
        exec(c, "UPDATE courses c SET capacity=GREATEST(capacity,(SELECT COUNT(*) FROM enrollments e WHERE e.course_id=c.id))");
        // 旧库只保存了教师姓名。保留原显示名，各同名课程关联同一个待启用教师账号。
        List<String> names = rows(c, "SELECT DISTINCT teacher_name FROM courses WHERE teacher_id IS NULL ORDER BY teacher_name", r -> r.getString(1));
        int nextTeacher = 1;
        for (String name : names) {
            String id;
            do { id = String.format(Locale.ROOT, "T%03d", nextTeacher++); }
            while (scalar(c, "SELECT COUNT(*) FROM users WHERE id=?", id) != 0);
            String username = available(c, "username", "teacher-" + id);
            exec(c, "INSERT INTO users(id,username,name,role,status,password_hash) VALUES(?,?,?,'TEACHER','DISABLED',?)",
                    id, username, name, PasswordUtil.hashPassword(PasswordUtil.token()));
            exec(c, "UPDATE courses SET teacher_id=? WHERE teacher_name=? AND teacher_id IS NULL", id, name);
        }
        String admin = available(c, "username", "registrar");
        String adminId = available(c, "id", "A001");
        Path credentials = file.resolveSibling(file.getFileName() + ".migration-admin.txt");
        if (Files.notExists(credentials)) {
            Path tmp = Files.createTempFile(file.getParent(), "migration-login-", ".tmp");
            try {
                Files.write(tmp, List.of(admin, PasswordUtil.token()), StandardCharsets.UTF_8);
                Files.move(tmp, credentials);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        List<String> login = Files.readAllLines(credentials, StandardCharsets.UTF_8);
        if (login.size() != 2 || !admin.equals(login.get(0)) || login.get(1).isBlank()) {
            throw new SQLException("迁移管理员凭据文件与旧库不匹配，请核对 " + credentials.getFileName());
        }
        exec(c, "INSERT INTO users(id,username,name,role,status,password_hash) VALUES(?,?,?,'ADMIN','ACTIVE',?)",
                adminId, admin, "教务管理员", PasswordUtil.hashPassword(login.get(1)));
    }

    private static String available(Connection c, String column, String base) throws SQLException {
        String candidate = base;
        for (int suffix = 2; scalar(c, "SELECT COUNT(*) FROM users WHERE " + column + "=?", candidate) != 0; suffix++) {
            candidate = base + "-" + suffix;
        }
        return candidate;
    }
}

