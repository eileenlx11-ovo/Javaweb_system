package edu.demo.dao;

import edu.demo.model.Models.CapacityRequest;
import edu.demo.model.Models.CourseAnnouncement;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 教师扩容申请与课程公告数据访问接口。 */
public interface TeacherActionDao {
    List<CapacityRequest> findRequestsByTeacher(Connection c, String teacherId) throws SQLException;

    List<CapacityRequest> findAllRequests(Connection c, String status) throws SQLException;

    CapacityRequest findRequestById(Connection c, String id) throws SQLException;

    long countPendingRequests(Connection c) throws SQLException;

    void insertRequest(Connection c, CapacityRequest req) throws SQLException;

    int reviewRequest(Connection c, String id, String status, String adminNote, long reviewedAt) throws SQLException;

    List<CourseAnnouncement> findAnnouncementsByCourse(Connection c, String courseId) throws SQLException;

    void insertAnnouncement(Connection c, CourseAnnouncement ann) throws SQLException;
}
