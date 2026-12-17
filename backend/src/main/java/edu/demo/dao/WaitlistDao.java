package edu.demo.dao;

import edu.demo.model.Models.WaitlistEntry;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** 候补选课数据访问接口（扩展功能）。 */
public interface WaitlistDao {
    List<WaitlistEntry> findByStudentId(Connection c, String studentId) throws SQLException;

    List<WaitlistEntry> findByCourseId(Connection c, String courseId) throws SQLException;

    Map<String, Integer> countGroupedByCourse(Connection c) throws SQLException;

    boolean exists(Connection c, String studentId, String courseId) throws SQLException;

    void insert(Connection c, String id, String studentId, String courseId, long createdAt) throws SQLException;

    int deleteById(Connection c, String id) throws SQLException;

    int deleteByStudentAndCourse(Connection c, String studentId, String courseId) throws SQLException;

    long countAll(Connection c) throws SQLException;
}
