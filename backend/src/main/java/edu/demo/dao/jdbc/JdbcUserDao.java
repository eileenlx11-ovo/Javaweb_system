package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.UserDao;
import edu.demo.model.Models.User;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** UserDao 的 JDBC 实现类。 */
public final class JdbcUserDao implements UserDao {

    public static User mapUser(ResultSet r) throws SQLException {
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
    public User findById(Connection c, String id) throws SQLException {
        return one(c, "SELECT " + USER_COLS + " FROM users WHERE id = ?", JdbcUserDao::mapUser, id);
    }

    @Override
    public User findByUsername(Connection c, String username) throws SQLException {
        return one(c, "SELECT " + USER_COLS + " FROM users WHERE username = ?", JdbcUserDao::mapUser, username);
    }

    @Override
    public String findPasswordHashById(Connection c, String id) throws SQLException {
        return one(c, "SELECT password_hash FROM users WHERE id = ?", r -> r.getString(1), id);
    }

    @Override
    public List<User> search(Connection c, String role, String status, String keyword) throws SQLException {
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
            sql.append(" AND LOCATE(LOWER(?), LOWER(id || ' ' || username || ' ' || name || ' ' || department || ' ' || major)) > 0");
            params.add(keyword.trim());
        }
        sql.append(" ORDER BY CASE role WHEN 'ADMIN' THEN 1 WHEN 'TEACHER' THEN 2 ELSE 3 END, grade, id");
        return rows(c, sql.toString(), JdbcUserDao::mapUser, params.toArray());
    }

    @Override
    public List<User> findTeachers(Connection c) throws SQLException {
        return rows(c, "SELECT " + USER_COLS + " FROM users WHERE role = 'TEACHER' ORDER BY id", JdbcUserDao::mapUser);
    }

    @Override
    public void insert(Connection c, User user, String passwordHash) throws SQLException {
        exec(c,
                "INSERT INTO users(id, username, name, role, status, department, grade, major, password_hash, revision, created_at) VALUES(?,?,?,?,?,?,?,?,?,0,?)",
                user.id(), user.username(), user.name(), user.role(), user.status(),
                user.department(), user.grade(), user.major(), passwordHash, user.createdAt());
    }

    @Override
    public int update(Connection c, String id, String name, String role, String status,
                      String department, int grade, String major) throws SQLException {
        return exec(c,
                "UPDATE users SET name = ?, role = ?, status = ?, department = ?, grade = ?, major = ? WHERE id = ?",
                name, role, status, department, grade, major, id);
    }

    @Override
    public int updateStatus(Connection c, String id, String status) throws SQLException {
        return exec(c, "UPDATE users SET status = ? WHERE id = ?", status, id);
    }

    @Override
    public int updatePasswordHash(Connection c, String id, String passwordHash) throws SQLException {
        return exec(c, "UPDATE users SET password_hash = ? WHERE id = ?", passwordHash, id);
    }

    @Override
    public long getRevision(Connection c, String id, boolean forUpdate) throws SQLException {
        return scalar(c, "SELECT revision FROM users WHERE id = ?" + (forUpdate ? " FOR UPDATE" : ""), id);
    }

    @Override
    public int incrementRevision(Connection c, String id) throws SQLException {
        return exec(c, "UPDATE users SET revision = revision + 1 WHERE id = ?", id);
    }

    @Override
    public long countByRole(Connection c, String role) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM users WHERE role = ?", role);
    }
    @Override
    public void incrementRevisionsForCourse(Connection c, String courseId) throws SQLException {
        exec(c, "UPDATE users SET revision=revision+1 WHERE id IN (SELECT student_id FROM enrollments WHERE course_id=?)", courseId);
    }
    @Override
    public long countActiveAdmins(Connection c) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM users WHERE role='ADMIN' AND status='ACTIVE'");
    }
}
