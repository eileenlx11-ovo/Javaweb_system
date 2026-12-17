package edu.demo.dao;

import edu.demo.model.WaitlistEntry;
import java.util.List;
import java.util.Map;

/** 候补选课数据访问接口（扩展功能）。 */
public interface WaitlistDao {
    List<WaitlistEntry> findByStudentId(String studentId);

    List<WaitlistEntry> findByCourseId(String courseId);

    Map<String, Integer> countGroupedByCourse();

    void insert(String id, String studentId, String courseId, long createdAt);

    int deleteById(String id);

    int deleteByStudentAndCourse(String studentId, String courseId);

    long countAll();
}
