package edu.demo.dao;

import edu.demo.model.Course;
import edu.demo.model.Term;
import edu.demo.model.CategoryCount;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** CourseDao 的 JDBC 实现类。 */
public final class JdbcCourseDao extends JdbcDao implements CourseDao {
    public JdbcCourseDao(TransactionManager tx) { super(tx); }

    static Course mapCourse(ResultSet r) throws SQLException {
        return new Course(
                r.getString("id"),
                r.getInt("term_id"),
                r.getString("name"),
                r.getString("course_group"),
                r.getString("teacher_id"),
                r.getString("teacher_name"),
                r.getInt("credits"),
                r.getInt("capacity"),
                r.getInt("min_students"),
                r.getString("category"),
                r.getInt("day_of_week"),
                r.getInt("start_period"),
                r.getInt("end_period"),
                r.getString("location"),
                r.getString("description"),
                r.getString("grading_policy"),
                r.getString("textbook"),
                r.getString("contact_info")
        );
    }

    @Override
    public void reserveSchedule() {
        reserve("schedule");
    }

    @Override
    public Course findById(String id) {
        return one("SELECT * FROM courses WHERE id = ?", JdbcCourseDao::mapCourse, id);
    }

    @Override
    public Course findByIdForUpdate(String id) {
        return one("SELECT * FROM courses WHERE id = ? FOR UPDATE", JdbcCourseDao::mapCourse, id);
    }

    @Override
    public List<CategoryCount> categoryCounts() {
        return rows("SELECT category, COUNT(*) FROM courses WHERE term_id=? GROUP BY category ORDER BY category",
                r -> new CategoryCount(r.getString(1), r.getInt(2)), Term.CURRENT_TERM_ID);
    }

    @Override
    public List<Course> search(String keyword, String category) {
        StringBuilder sql = new StringBuilder("SELECT * FROM courses WHERE term_id=?");
        List<Object> params = new ArrayList<>();
        params.add(Term.CURRENT_TERM_ID);
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(CONCAT(id, ' ', name, ' ', teacher_name, ' ', category, ' ', location, ' ', course_group))) > 0");
            params.add(keyword.trim());
        }
        if (category != null && !category.isBlank() && !"ALL".equalsIgnoreCase(category)) {
            sql.append(" AND category = ?");
            params.add(category.trim());
        }
        sql.append(" ORDER BY id");
        return rows(sql.toString(), JdbcCourseDao::mapCourse, params.toArray());
    }

    @Override
    public List<Course> findByTeacherId(String teacherId) {
        return rows(
                "SELECT * FROM courses WHERE teacher_id = ? ORDER BY day_of_week, start_period, id",
                JdbcCourseDao::mapCourse, teacherId);
    }

    @Override
    public boolean wouldDuplicateSubject(Course proposed) {
        // 同一名学生的正式课表和预选课表合在一起也不能出现两个平行班。
        String choices = "(SELECT student_id, course_id FROM enrollments UNION ALL "
                + "SELECT student_id, course_id FROM favorites WHERE in_draft)";
        return scalar("SELECT COUNT(*) FROM " + choices + " a JOIN " + choices + " b "
                + "ON a.student_id=b.student_id AND a.course_id<>b.course_id "
                + "JOIN courses t ON t.id=b.course_id WHERE a.course_id=? AND t.term_id=? AND t.course_group=?",
                proposed.id(), proposed.termId(), proposed.courseGroup()) > 0;
    }

    @Override
    public List<Course> findByGroup(String courseGroup) {
        if (courseGroup == null || courseGroup.isBlank()) return List.of();
        return rows("SELECT * FROM courses WHERE course_group = ? ORDER BY id", JdbcCourseDao::mapCourse, courseGroup);
    }

    @Override
    public List<Course> findOverlappingByTeacher(String teacherId, int day, int startPeriod, int endPeriod, String excludeCourseId) {
        return rows(
                "SELECT * FROM courses WHERE teacher_id = ? AND day_of_week = ? AND start_period <= ? AND end_period >= ? AND id <> ?",
                JdbcCourseDao::mapCourse, teacherId, day, endPeriod, startPeriod, excludeCourseId == null ? "" : excludeCourseId);
    }

    @Override
    public List<Course> findOverlappingByLocation(String location, int day, int startPeriod, int endPeriod, String excludeCourseId) {
        return rows(
                "SELECT * FROM courses WHERE LOWER(TRIM(location)) = LOWER(TRIM(?)) AND day_of_week = ? AND start_period <= ? AND end_period >= ? AND id <> ?",
                JdbcCourseDao::mapCourse, location, day, endPeriod, startPeriod, excludeCourseId == null ? "" : excludeCourseId);
    }

    @Override
    public void insert(Course course) {
        exec(
                "INSERT INTO courses(id, term_id, name, course_group, teacher_id, teacher_name, credits, capacity, min_students, "
                        + "category, day_of_week, start_period, end_period, location, description, grading_policy, textbook, contact_info) "
                        + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                course.id(), course.termId(), course.name(), course.courseGroup(), course.teacherId(), course.teacher(),
                course.credits(), course.capacity(), course.minStudents(), course.category(),
                course.day(), course.startPeriod(), course.endPeriod(), course.location(), course.description(),
                course.gradingPolicy(), course.textbook(), course.contactInfo());
    }

    @Override
    public int update(Course course) {
        return exec(
                "UPDATE courses SET name = ?, course_group = ?, teacher_id = ?, teacher_name = ?, credits = ?, capacity = ?, "
                        + "min_students = ?, category = ?, day_of_week = ?, start_period = ?, end_period = ?, location = ?, description = ? "
                        + "WHERE id = ?",
                course.name(), course.courseGroup(), course.teacherId(), course.teacher(), course.credits(), course.capacity(),
                course.minStudents(), course.category(), course.day(), course.startPeriod(), course.endPeriod(),
                course.location(), course.description(), course.id());
    }

    @Override
    public int updateTeachingInfo(String courseId, String gradingPolicy, String textbook, String contactInfo) {
        return exec(
                "UPDATE courses SET grading_policy = ?, textbook = ?, contact_info = ? WHERE id = ?",
                gradingPolicy, textbook, contactInfo, courseId);
    }

    @Override
    public int updateCapacityAndLocation(String courseId, int newCapacity, String newLocation) {
        if (newLocation != null && !newLocation.isBlank()) {
            return exec("UPDATE courses SET capacity = ?, location = ? WHERE id = ?", newCapacity, newLocation, courseId);
        }
        return exec("UPDATE courses SET capacity = ? WHERE id = ?", newCapacity, courseId);
    }

    @Override
    public int deleteById(String id) {
        return exec("DELETE FROM courses WHERE id = ?", id);
    }

    @Override
    public void syncTeacherName(String teacherId, String teacherName) {
        exec("UPDATE courses SET teacher_name = ? WHERE teacher_id = ?", teacherName, teacherId);
    }

    @Override
    public long countAll() {
        return scalar("SELECT COUNT(*) FROM courses");
    }
}
