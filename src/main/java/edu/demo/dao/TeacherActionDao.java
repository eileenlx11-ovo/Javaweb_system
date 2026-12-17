package edu.demo.dao;

import edu.demo.model.CapacityRequest;
import edu.demo.model.CourseAnnouncement;
import java.util.List;

/** 教师扩容申请与课程公告数据访问接口。 */
public interface TeacherActionDao {
    List<CapacityRequest> findRequestsByTeacher(String teacherId);

    List<CapacityRequest> findAllRequests(String status);

    CapacityRequest findRequestById(String id);

    long countPendingRequests();

    void insertRequest(CapacityRequest req);

    int reviewRequest(String id, String status, String adminNote, long reviewedAt);

    List<CourseAnnouncement> findAnnouncementsByCourse(String courseId);

    void insertAnnouncement(CourseAnnouncement ann);
}
