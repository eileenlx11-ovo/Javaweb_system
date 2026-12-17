package edu.demo.dao;

import edu.demo.model.Models.Course;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 课程数据访问接口。 */
public interface CourseDao {
    Course findById(Connection c, String id) throws SQLException;

    Course findByIdForUpdate(Connection c, String id) throws SQLException;

    List<java.util.Map<String,Object>> categoryCounts(Connection c) throws SQLException;

    List<Course> search(Connection c, String keyword, String category) throws SQLException;

    List<Course> findByTeacherId(Connection c, String teacherId) throws SQLException;

    List<Course> findByGroup(Connection c, String courseGroup) throws SQLException;

    boolean wouldDuplicateSubject(Connection c, Course proposed) throws SQLException;

    List<Course> findOverlappingByTeacher(Connection c, String teacherId, int day, int startPeriod, int endPeriod, String excludeCourseId) throws SQLException;

    List<Course> findOverlappingByLocation(Connection c, String location, int day, int startPeriod, int endPeriod, String excludeCourseId) throws SQLException;

    void insert(Connection c, Course course) throws SQLException;

    int update(Connection c, Course course) throws SQLException;

    int updateTeachingInfo(Connection c, String courseId, String gradingPolicy, String textbook, String contactInfo) throws SQLException;

    int updateCapacityAndLocation(Connection c, String courseId, int newCapacity, String newLocation) throws SQLException;

    int deleteById(Connection c, String id) throws SQLException;

    void syncTeacherName(Connection c, String teacherId, String teacherName) throws SQLException;

    long countAll(Connection c) throws SQLException;
}
