package edu.demo.dao;

import edu.demo.model.Models.User;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 用户数据访问接口（管理员、教师、学生统一持久化契约）。 */
public interface UserDao {
    User findById(Connection c, String id) throws SQLException;

    User findByUsername(Connection c, String username) throws SQLException;

    /** 老库如果存在用户名与他人编号同名的情况，原有用户名优先。 */
    default User findByLogin(Connection c, String account) throws SQLException {
        User user = findByUsername(c, account);
        return user != null ? user : findById(c, account);
    }

    String findPasswordHashById(Connection c, String id) throws SQLException;

    List<User> search(Connection c, String role, String status, String keyword) throws SQLException;

    List<User> findTeachers(Connection c) throws SQLException;

    void insert(Connection c, User user, String passwordHash) throws SQLException;

    int update(Connection c, String id, String name, String role, String status, String department, int grade, String major) throws SQLException;

    int updateStatus(Connection c, String id, String status) throws SQLException;

    int updatePasswordHash(Connection c, String id, String passwordHash) throws SQLException;

    long getRevision(Connection c, String id, boolean forUpdate) throws SQLException;

    int incrementRevision(Connection c, String id) throws SQLException;

    long countByRole(Connection c, String role) throws SQLException;
    void incrementRevisionsForCourse(Connection c, String courseId) throws SQLException;
    long countActiveAdmins(Connection c) throws SQLException;
}
