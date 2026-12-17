package edu.demo.dao;

import edu.demo.model.User;
import edu.demo.model.UserCredential;
import java.util.List;

/** 用户数据访问接口（管理员、教师、学生统一持久化契约）。 */
public interface UserDao {
    void reserveLogins(java.util.Collection<String> accounts);

    User findById(String id);

    UserCredential findCredential(String account);

    boolean loginExists(String account);

    void lockActiveAdmins();

    long sharedRevision(String id);

    String findPasswordHashById(String id);

    List<User> search(String role, String status, String keyword);

    List<User> findTeachers();

    void insert(User user, String passwordHash);

    int update(String id, String name, String role, String status, String department, int grade, String major);

    int updateStatus(String id, String status);

    int updatePasswordHash(String id, String passwordHash);

    long getRevision(String id, boolean forUpdate);

    int incrementRevision(String id);

    long countByRole(String role);
    void incrementRevisionsForCourse(String courseId);
    long countActiveAdmins();
}
