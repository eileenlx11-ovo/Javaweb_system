package edu.demo.dao;

import edu.demo.model.User;
import edu.demo.model.UserCredential;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** UserDao 的 JDBC 实现类。 */
public final class JdbcUserDao extends JdbcDao implements UserDao {
    public JdbcUserDao(TransactionManager tx) { super(tx); }

    static User mapUser(ResultSet r) throws SQLException {
        return new User(
                r.getString("id"),
                r.getString("username"),
                r.getString("name"),
                r.getString("role"),
                r.getString("status"),
                r.getString("department"),
                r.getInt("grade"),
                r.getString("major"),
                r.getLong("created_at")
        );
    }

    private static final String USER_COLS = "id, username, name, role, status, department, grade, major, created_at";

    @Override
    public void reserveLogins(java.util.Collection<String> accounts) {
        for (String name : new java.util.TreeSet<>(accounts)) reserve("login:" + name);
    }

    @Override
    public User findById(String id) {
        return one("SELECT " + USER_COLS + " FROM users WHERE id = ?", JdbcUserDao::mapUser, id);
    }

    @Override
    public UserCredential findCredential(String account) {
        // 兼容存量歧义账号，用户名优先。锁至颁发凭据提交，防止与重置密码交错。
        return one("SELECT " + USER_COLS + ", password_hash FROM users WHERE username=? OR id=? "
                + "ORDER BY (username=?) DESC LIMIT 1 FOR UPDATE",
                r -> new UserCredential(mapUser(r), r.getString("password_hash")), account, account, account);
    }

    @Override
    public boolean loginExists(String account) {
        return scalar("SELECT COUNT(*) FROM users WHERE username=? OR id=?", account, account) > 0;
    }

    @Override
    public void lockActiveAdmins() {
        rows("SELECT id FROM users WHERE role='ADMIN' AND status='ACTIVE' ORDER BY id FOR UPDATE", r -> r.getString(1));
    }

    @Override
    public long sharedRevision(String id) {
        return scalar("SELECT revision FROM users WHERE id=? FOR SHARE", id);
    }

    @Override
    public String findPasswordHashById(String id) {
        return one("SELECT password_hash FROM users WHERE id = ? FOR UPDATE", r -> r.getString(1), id);
    }

    @Override
    public List<User> search(String role, String status, String keyword) {
        StringBuilder sql = new StringBuilder("SELECT " + USER_COLS + " FROM users WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (role != null && !role.isBlank() && !"ALL".equalsIgnoreCase(role)) {
            sql.append(" AND role = ?");
            params.add(role.toUpperCase());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND status = ?");
            params.add(status.toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(CONCAT(id, ' ', username, ' ', name, ' ', department, ' ', major))) > 0");
            params.add(keyword.trim());
        }
        sql.append(" ORDER BY CASE role WHEN 'ADMIN' THEN 1 WHEN 'TEACHER' THEN 2 ELSE 3 END, grade, id");
        return rows(sql.toString(), JdbcUserDao::mapUser, params.toArray());
    }

    @Override
    public List<User> findTeachers() {
        return rows("SELECT " + USER_COLS + " FROM users WHERE role = 'TEACHER' ORDER BY id", JdbcUserDao::mapUser);
    }

    @Override
    public void insert(User user, String passwordHash) {
        exec(
                "INSERT INTO users(id, username, name, role, status, department, grade, major, password_hash, revision, created_at) VALUES(?,?,?,?,?,?,?,?,?,0,?)",
                user.id(), user.username(), user.name(), user.role(), user.status(),
                user.department(), user.grade(), user.major(), passwordHash, user.createdAt());
    }

    @Override
    public int update(String id, String name, String role, String status,
                      String department, int grade, String major) {
        return exec(
                "UPDATE users SET name = ?, role = ?, status = ?, department = ?, grade = ?, major = ? WHERE id = ?",
                name, role, status, department, grade, major, id);
    }

    @Override
    public int updateStatus(String id, String status) {
        return exec("UPDATE users SET status = ? WHERE id = ?", status, id);
    }

    @Override
    public int updatePasswordHash(String id, String passwordHash) {
        return exec("UPDATE users SET password_hash = ? WHERE id = ?", passwordHash, id);
    }

    @Override
    public long getRevision(String id, boolean forUpdate) {
        return scalar("SELECT revision FROM users WHERE id = ?" + (forUpdate ? " FOR UPDATE" : ""), id);
    }

    @Override
    public int incrementRevision(String id) {
        return exec("UPDATE users SET revision = revision + 1 WHERE id = ?", id);
    }

    @Override
    public long countByRole(String role) {
        return scalar("SELECT COUNT(*) FROM users WHERE role = ?", role);
    }
    @Override
    public void incrementRevisionsForCourse(String courseId) {
        exec("UPDATE users SET revision=revision+1 WHERE id IN (SELECT student_id FROM enrollments WHERE course_id=?)", courseId);
    }
    @Override
    public long countActiveAdmins() {
        return scalar("SELECT COUNT(*) FROM users WHERE role='ADMIN' AND status='ACTIVE'");
    }
}
