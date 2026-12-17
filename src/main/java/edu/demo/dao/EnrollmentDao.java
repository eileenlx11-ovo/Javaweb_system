package edu.demo.dao;

import edu.demo.model.CourseRosterStudent;
import edu.demo.model.Enrollment;
import edu.demo.model.Course;
import java.util.List;
import java.util.Map;

/** 选课记录数据访问接口。 */
public interface EnrollmentDao {
    List<Enrollment> findByStudentId(String studentId);

    List<CourseRosterStudent> findRosterByCourseId(String courseId);

    long countByCourseId(String courseId);

    Map<String, Integer> countGroupedByCourse();

    void insert(String id, String studentId, String courseId, long createdAt);

    int updateCourse(String enrollmentId, String studentId, String newCourseId);

    int deleteById(String studentId, String enrollmentId);

    String findCourseIdByEnrollmentId(String enrollmentId);

    int deleteAnyById(String enrollmentId);

    int deleteAllByStudentId(String studentId);

    long countAll();
    String conflictingCourse(Course proposed);
    int highestCreditTotal(int termId, String enrolledIn);
}
