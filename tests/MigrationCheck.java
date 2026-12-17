package edu.demo;

import edu.demo.util.Database;
import edu.demo.util.PasswordUtil;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.List;
import java.util.zip.ZipFile;
import org.h2.tools.RunScript;
import static edu.demo.util.Database.*;

final class MigrationCheck {
    private static Connection raw(Path file) throws SQLException {
        return DriverManager.getConnection("jdbc:h2:file:" + file.toAbsolutePath().toString().replace('\\','/') + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
    }

    private static List<String> enrollments(Connection c) throws SQLException {
        return rows(c, "SELECT id,student_id,course_id FROM enrollments ORDER BY id",
                r -> String.join("/", r.getString(1), r.getString(2), r.getString(3)));
    }

    private static void loadV1(Connection c) throws Exception {
        for (String name : List.of("schema.sql", "seed.sql")) {
            try (var text = Files.newBufferedReader(Path.of("tests","fixtures","v1",name))) {
                RunScript.execute(c, text);
            }
        }
        exec(c, "INSERT INTO schema_version VALUES(1)");
    }

    // 为 Tomcat 的端到端测试建立一份独立旧库。绝不复用已有文件。
    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        Files.createDirectories(file.getParent());
        if (Files.exists(Path.of(file + ".mv.db"))) throw new IllegalArgumentException("测试库已存在");
        try (Connection c=raw(file)) {
            loadV1(c);
            exec(c,"INSERT INTO enrollments VALUES('V1-ALPHA','S001','C002'),('V1-BETA','S002','C005')");
        }
    }

    static void run(Path root) throws Exception {
        Path file = root.resolve("legacy");
        List<String> original;
        String remember = PasswordUtil.token();
        String session = PasswordUtil.token();
        try (Connection c = raw(file)) {
            loadV1(c);
            exec(c, "UPDATE students SET revision=17 WHERE id='S001'");
            exec(c, "INSERT INTO students SELECT 'A001','registrar','原学生',password_hash,0 FROM students WHERE id='S001'");
            exec(c, "INSERT INTO students SELECT 'T001','teacher-T002','原学生二',password_hash,0 FROM students WHERE id='S001'");
            exec(c, "UPDATE courses SET name=?,teacher=? WHERE id='C002'", "数据库 \"研讨\" & 实践", "赵老师");
            exec(c, "INSERT INTO courses SELECT 'H999',term_id,'自定义课',teacher,credits,category,day_of_week,start_period,end_period,location,description FROM courses WHERE id='C005'");
            exec(c, "INSERT INTO enrollments VALUES('OLD-01','S001','H999'),('OLD-02','S002','C002'),('OLD-03','A001','H999')");
            for (int i=0; i<40; i++) {
                exec(c, "INSERT INTO students SELECT ?,?,name,password_hash,0 FROM students WHERE id='S001'", "X"+i,"x"+i);
                exec(c, "INSERT INTO enrollments VALUES(?,?, 'H999')","EX-"+i, "X"+i);
            }
            long expires = System.currentTimeMillis()+3600000;
            exec(c,"INSERT INTO remember_tokens VALUES(?,?,?)",PasswordUtil.digest(remember),"S001",expires);
            exec(c,"INSERT INTO auth_sessions VALUES(?,?,?,?,?)",PasswordUtil.digest(session),"S001","old-csrf",expires,PasswordUtil.digest(remember));
            original=enrollments(c);
        }
        // 制造 DDL 已提交、DML 尚未提交的中断。重跑须恢复同一份旧记录。
        Path adminFile=file.resolveSibling("legacy.migration-admin.txt");
        Files.writeString(adminFile,"incomplete");
        try {
            new Database(file).close();
            throw new AssertionError("incomplete migration accepted");
        } catch (SQLException expected) {
            if (!expected.getMessage().contains("凭据文件")) throw expected;
        }
        try (Connection c=raw(file)) {
            DatabaseCheck.require(scalar(c,"SELECT MAX(version) FROM schema_version")==1 && original.equals(enrollments(c)), "failed upgrade changed records");
        }
        Files.delete(adminFile);
        for (int open=0; open<2; open++) {
            Database db=new Database(file);
            try {
                db.read(c -> {
                    DatabaseCheck.require(scalar(c,"SELECT MAX(version) FROM schema_version")==Database.CURRENT_SCHEMA_VERSION && original.equals(enrollments(c)),"lost original enrollment identity or owner");
                    DatabaseCheck.require(scalar(c,"SELECT COUNT(*) FROM users WHERE role='STUDENT'")==44, "student count");
                    DatabaseCheck.require(scalar(c,"SELECT COUNT(*) FROM users WHERE id='S001' AND username='admin' AND role='STUDENT' AND revision=17")==1, "legacy identity");
                    DatabaseCheck.require(scalar(c,"SELECT COUNT(*) FROM courses WHERE id='H999' AND capacity=42")==1, "custom course or capacity lost");
                    DatabaseCheck.require(scalar(c,"SELECT COUNT(*) FROM courses WHERE id='C002' AND name=? AND teacher_name=? AND teacher_id IS NOT NULL","数据库 \"研讨\" & 实践","赵老师")==1,"renamed course or teacher lost");
                    DatabaseCheck.require(scalar(c,"SELECT credit_limit FROM terms WHERE id=1")==14,"term lost");
                    DatabaseCheck.require(scalar(c,"SELECT COUNT(*) FROM users WHERE role='ADMIN' AND status='ACTIVE'")==1,"wrong administrator count");
                    return null;
                });
                var auth=DatabaseCheck.authService(db);
                DatabaseCheck.require(auth.current(session).user().id().equals("S001"),"old session lost");
                DatabaseCheck.require(auth.create("admin","123456",false,false,null,null).identity().user().isStudent(),"student password or role changed");
                var admin=Files.readAllLines(adminFile,StandardCharsets.UTF_8);
                DatabaseCheck.require(admin.get(0).equals("registrar-2") && auth.create(admin.get(0),admin.get(1),false,false,null,null).identity().user().isAdmin(),"admin collision");
                DatabaseCheck.require(auth.create("","",false,true,null,remember).identity().user().id().equals("S001"),"remember token lost");
            } finally { db.close(); }
        }
        // 从自动备份还原到另一个文件，检查备份确实是升级前的可用旧库。
        Path restored=root.resolve("restored");
        try (ZipFile zip=new ZipFile(file.resolveSibling("legacy.before-v2.zip").toFile())) {
            var entry=zip.stream().filter(e -> e.getName().endsWith(".mv.db")).findFirst().orElseThrow();
            try(var in=zip.getInputStream(entry)) { Files.copy(in,restored.resolveSibling("restored.mv.db")); }
        }
        try(Connection c=raw(restored)) {
            DatabaseCheck.require(scalar(c,"SELECT MAX(version) FROM schema_version")==1 && original.equals(enrollments(c)), "invalid v1 backup");
        }
        System.out.println("PASS migration: before=" + original.size() + " after=" + original.size() + " reopened=" + original.size() + " restored_backup=" + original.size() + "; IDs, owners, courses, login and retry verified");
        try(Connection c=raw(file)) { exec(c,"INSERT INTO schema_version VALUES(99)"); }
        try { new Database(file).close(); throw new AssertionError("unknown version accepted"); }
        catch(SQLException expected) { if(!expected.getMessage().contains("99")) throw expected; }
        try(Connection c=raw(file)) { DatabaseCheck.require(original.equals(enrollments(c)), "unsupported version changed data"); }
    }
}

