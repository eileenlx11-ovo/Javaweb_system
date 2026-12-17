package edu.demo.dao;

import edu.demo.model.Models.CourseRosterStudent;
import edu.demo.model.Models.Enrollment;
import edu.demo.model.Models.Course;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** 选课记录数据访问接口。 */
public interface EnrollmentDao {
    List<Enrollment> findByStudentId(Connection c, String studentId) throws SQLException;

    List<CourseRosterStudent> findRosterByCourseId(Connection c, String courseId) throws SQLException;

    long countByCourseId(Connection c, String courseId) throws SQLException;

    Map<String, Integer> countGroupedByCourse(Connection c) throws SQLException;

    void insert(Connection c, String id, String studentId, String courseId, long createdAt) throws SQLException;

    int updateCourse(Connection c, String enrollmentId, String studentId, String newCourseId) throws SQLException;

    int deleteById(Connection c, String studentId, String enrollmentId) throws SQLException;

    String findCourseIdByEnrollmentId(Connection c, String enrollmentId) throws SQLException;

    int deleteAnyById(Connection c, String enrollmentId) throws SQLException;

    int deleteAllByStudentId(Connection c, String studentId) throws SQLException;

    long countAll(Connection c) throws SQLException;
    String conflictingCourse(Connection c, Course proposed) throws SQLException;
    int highestCreditTotal(Connection c, int termId, String enrolledIn) throws SQLException;
}
