package edu.demo.dao;

import edu.demo.model.Course;
import edu.demo.model.CategoryCount;
import java.util.List;

/** 课程数据访问接口。 */
public interface CourseDao {
    void reserveSchedule();

    Course findById(String id);

    Course findByIdForUpdate(String id);

    List<CategoryCount> categoryCounts();

    List<Course> search(String keyword, String category);

    List<Course> findByTeacherId(String teacherId);

    List<Course> findByGroup(String courseGroup);

    boolean wouldDuplicateSubject(Course proposed);

    List<Course> findOverlappingByTeacher(String teacherId, int day, int startPeriod, int endPeriod, String excludeCourseId);

    List<Course> findOverlappingByLocation(String location, int day, int startPeriod, int endPeriod, String excludeCourseId);

    void insert(Course course);

    int update(Course course);

    int updateTeachingInfo(String courseId, String gradingPolicy, String textbook, String contactInfo);

    int updateCapacityAndLocation(String courseId, int newCapacity, String newLocation);

    int deleteById(String id);

    void syncTeacherName(String teacherId, String teacherName);

    long countAll();
}
