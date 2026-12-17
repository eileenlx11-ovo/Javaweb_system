import edu.demo.util.Database;
import edu.demo.util.PasswordUtil;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static edu.demo.util.Database.*;

/** 只在首次部署时离线运行。所有写操作限于全新目录，导入不会打开或修改原始数据库。 */
public final class CloudInit {
    public static void main(String[] args) throws Exception {
        if (!SERVER_BUILD || (args.length != 1 && args.length != 2))
            throw new IllegalArgumentException("需要云端 WAR、空目录和可选的离线 v5 数据库副本");
        Path dir = Path.of(args[0]);
        Path base = dir.resolve("student-registration");
        Path file = dir.resolve("student-registration.mv.db");
        if (Files.exists(file)) throw new IllegalStateException("目标文件已存在，禁止重复初始化");
        // 安装器从控制台隐藏输入，通过匿名管道传入，口令不出现在命令行和文件中。
        String password = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (!PasswordUtil.validNewPassword(password)) throw new IllegalArgumentException(PasswordUtil.passwordHint());
        boolean importing = args.length == 2;
        if (importing) {
            Path src = Path.of(args[1]);
            if (!Files.isRegularFile(src) || Files.size(src) == 0 || !src.toString().endsWith(".mv.db"))
                throw new IllegalArgumentException("只接受离线 H2 .mv.db 副本");
            Files.copy(src, file);
            try (var c = java.sql.DriverManager.getConnection("jdbc:h2:file:" +
                    base.toAbsolutePath().toString().replace('\\','/') + ";IFEXISTS=TRUE", "sa", "")) {
                if (scalar(c,"SELECT MAX(version) FROM schema_version") != CURRENT_SCHEMA_VERSION
                        || scalar(c,"SELECT COUNT(*) FROM information_schema.tables WHERE table_name='SERVER_SETUP'") != 0)
                    throw new IllegalStateException("这里只能首次导入对应版本的课堂库。云端版升级请使用 update。");
            }
        }
        Database db = new Database(base);
        try {
            db.write(c -> {
                exec(c,"CREATE TABLE server_setup(ready BOOLEAN PRIMARY KEY)");
                if (importing) {
                    // 只处理复制后的课堂库。撤销旧的自动登录凭证，锁定仍使用演示密码的账户。
                    exec(c,"DELETE FROM auth_sessions");
                    exec(c,"DELETE FROM remember_tokens");
                    for (String[] row : rows(c, "SELECT id,password_hash FROM users WHERE id <> 'A001'",
                            r -> new String[]{r.getString(1),r.getString(2)})) {
                        if (PasswordUtil.verifyPassword("123456",row[1]))
                            exec(c,"UPDATE users SET status='DISABLED',password_hash='!' WHERE id=?",row[0]);
                    }
                    if (exec(c,"UPDATE users SET password_hash=?,status='ACTIVE' WHERE id='A001' AND role='ADMIN'",
                            PasswordUtil.hashPassword(password)) != 1)
                        throw new java.sql.SQLException("缺少 A001 管理员，未导入");
                } else {
                    exec(c,"INSERT INTO users(id, username, name, role, department, grade, password_hash, created_at) "
                            + "VALUES('A001','admin','教务管理员','ADMIN','教务处',0,?,?)",
                            PasswordUtil.hashPassword(password),System.currentTimeMillis());
                }
                exec(c,"INSERT INTO server_setup(ready) VALUES(TRUE)");
                System.out.printf("courses=%d enrollments=%d active_users=%d%n",
                        scalar(c,"SELECT COUNT(*) FROM courses"), scalar(c,"SELECT COUNT(*) FROM enrollments"),
                        scalar(c,"SELECT COUNT(*) FROM users WHERE status='ACTIVE'"));
                return null;
            });
        } finally {
            db.close();
        }
    }
}
