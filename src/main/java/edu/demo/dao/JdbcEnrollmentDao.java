package edu.demo.dao;

import edu.demo.model.CourseRosterStudent;
import edu.demo.model.Enrollment;
import edu.demo.model.Course;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** EnrollmentDao 的 JDBC 实现类。 */
public final class JdbcEnrollmentDao extends JdbcDao implements EnrollmentDao {
    public JdbcEnrollmentDao(TransactionManager tx) { super(tx); }

    @Override
    public List<Enrollment> findByStudentId(String studentId) {
        return rows(
                "SELECT c.*, e.id AS enrollment_id, e.created_at AS enrolled_at "
                        + "FROM enrollments e JOIN courses c ON e.course_id = c.id "
                        + "WHERE e.student_id = ? ORDER BY c.day_of_week, c.start_period, c.id",
                r -> new Enrollment(
                        r.getString("enrollment_id"),
                        JdbcCourseDao.mapCourse(r),
                        r.getLong("enrolled_at")
                ),
                studentId);
    }

    @Override
    public List<CourseRosterStudent> findRosterByCourseId(String courseId) {
        return rows(
                "SELECT e.id AS enrollment_id, u.id AS student_id, u.username, u.name, u.department, u.grade, u.major, e.created_at AS enrolled_at "
                        + "FROM enrollments e JOIN users u ON e.student_id = u.id "
                        + "WHERE e.course_id = ? ORDER BY e.created_at, u.id",
                r -> new CourseRosterStudent(
                        r.getString("enrollment_id"),
                        r.getString("student_id"),
                        r.getString("username"),
                        r.getString("name"),
                        r.getString("department"),
                        r.getInt("grade"),
                        r.getString("major"),
                        r.getLong("enrolled_at")
                ),
                courseId);
    }

    @Override
    public long countByCourseId(String courseId) {
        return scalar("SELECT COUNT(*) FROM enrollments WHERE course_id = ?", courseId);
    }

    @Override
    public Map<String, Integer> countGroupedByCourse() {
        Map<String, Integer> map = new HashMap<>();
        rows("SELECT course_id, COUNT(*) AS cnt FROM enrollments GROUP BY course_id", r -> {
            map.put(r.getString("course_id"), r.getInt("cnt"));
            return null;
        });
        return map;
    }

    @Override
    public void insert(String id, String studentId, String courseId, long createdAt) {
        exec("INSERT INTO enrollments(id, student_id, course_id, created_at) VALUES(?,?,?,?)",
                id, studentId, courseId, createdAt);
    }

    @Override
    public int updateCourse(String enrollmentId, String studentId, String newCourseId) {
        return exec("UPDATE enrollments SET course_id = ? WHERE id = ? AND student_id = ?",
                newCourseId, enrollmentId, studentId);
    }

    @Override
    public int deleteById(String studentId, String enrollmentId) {
        return exec("DELETE FROM enrollments WHERE student_id = ? AND id = ?", studentId, enrollmentId);
    }

    @Override
    public String findCourseIdByEnrollmentId(String enrollmentId) {
        return one("SELECT course_id FROM enrollments WHERE id = ?", r -> r.getString(1), enrollmentId);
    }

    @Override
    public int deleteAnyById(String enrollmentId) {
        return exec("DELETE FROM enrollments WHERE id = ?", enrollmentId);
    }

    @Override
    public int deleteAllByStudentId(String studentId) {
        return exec("DELETE FROM enrollments WHERE student_id = ?", studentId);
    }

    @Override
    public long countAll() {
        return scalar("SELECT COUNT(*) FROM enrollments");
    }
    @Override
    public String conflictingCourse(Course proposed) {
        return one("SELECT other.id, other.name FROM enrollments own "
                + "JOIN enrollments peer ON peer.student_id=own.student_id AND peer.course_id<>own.course_id "
                + "JOIN courses other ON other.id=peer.course_id WHERE own.course_id=? AND other.term_id=? "
                + "AND other.day_of_week=? AND other.start_period<=? AND other.end_period>=? "
                + "ORDER BY other.id LIMIT 1", r -> r.getString(1) + " " + r.getString(2),
                proposed.id(), proposed.termId(), proposed.day(), proposed.endPeriod(), proposed.startPeriod());
    }
    @Override
    public int highestCreditTotal(int termId, String enrolledIn) {
        String sql = "SELECT COALESCE(MAX(total),0) FROM (SELECT SUM(k.credits) AS total FROM enrollments e "
                + "JOIN courses k ON k.id=e.course_id WHERE k.term_id=? "
                + (enrolledIn == null ? "" : "AND EXISTS(SELECT 1 FROM enrollments x WHERE x.student_id=e.student_id AND x.course_id=?) ")
                + "GROUP BY e.student_id) totals";
        return (int) (enrolledIn == null ? scalar(sql, termId) : scalar(sql, termId, enrolledIn));
    }
}
