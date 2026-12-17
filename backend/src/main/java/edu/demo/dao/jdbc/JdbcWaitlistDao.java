package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.WaitlistDao;
import edu.demo.model.Models.WaitlistEntry;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** WaitlistDao 的 JDBC 实现类。 */
public final class JdbcWaitlistDao implements WaitlistDao {

    @Override
    public List<WaitlistEntry> findByStudentId(Connection c, String studentId) throws SQLException {
        List<WaitlistEntry> raw = rows(c,
                "SELECT c.*, w.id AS waitlist_id, w.student_id, w.course_id, w.created_at AS wait_created_at "
                        + "FROM waitlists w JOIN courses c ON w.course_id = c.id "
                        + "WHERE w.student_id = ? ORDER BY w.created_at, w.id",
                r -> new WaitlistEntry(
                        r.getString("waitlist_id"),
                        r.getString("student_id"),
                        r.getString("course_id"),
                        JdbcCourseDao.mapCourse(r),
                        1,
                        r.getLong("wait_created_at")
                ),
                studentId);
        List<WaitlistEntry> positioned = new ArrayList<>(raw.size());
        for (WaitlistEntry entry : raw) {
            long ahead = scalar(c,
                    "SELECT COUNT(*) FROM waitlists WHERE course_id = ? AND (created_at < ? OR (created_at = ? AND id < ?))",
                    entry.courseId(), entry.createdAt(), entry.createdAt(), entry.id());
            positioned.add(new WaitlistEntry(
                    entry.id(), entry.studentId(), entry.courseId(), entry.course(), (int) ahead + 1, entry.createdAt()));
        }
        return positioned;
    }

    @Override
    public List<WaitlistEntry> findByCourseId(Connection c, String courseId) throws SQLException {
        List<WaitlistEntry> list = rows(c,
                "SELECT c.*, w.id AS waitlist_id, w.student_id, w.course_id, w.created_at AS wait_created_at "
                        + "FROM waitlists w JOIN courses c ON w.course_id = c.id "
                        + "WHERE w.course_id = ? ORDER BY w.created_at ASC, w.id ASC",
                r -> new WaitlistEntry(
                        r.getString("waitlist_id"),
                        r.getString("student_id"),
                        r.getString("course_id"),
                        JdbcCourseDao.mapCourse(r),
                        0,
                        r.getLong("wait_created_at")
                ),
                courseId);
        List<WaitlistEntry> numbered = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            WaitlistEntry e = list.get(i);
            numbered.add(new WaitlistEntry(e.id(), e.studentId(), e.courseId(), e.course(), i + 1, e.createdAt()));
        }
        return numbered;
    }

    @Override
    public Map<String, Integer> countGroupedByCourse(Connection c) throws SQLException {
        Map<String, Integer> map = new HashMap<>();
        rows(c, "SELECT course_id, COUNT(*) AS cnt FROM waitlists GROUP BY course_id", r -> {
            map.put(r.getString("course_id"), r.getInt("cnt"));
            return null;
        });
        return map;
    }

    @Override
    public boolean exists(Connection c, String studentId, String courseId) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM waitlists WHERE student_id = ? AND course_id = ?",
                studentId, courseId) > 0;
    }

    @Override
    public void insert(Connection c, String id, String studentId, String courseId, long createdAt) throws SQLException {
        exec(c, "INSERT INTO waitlists(id, student_id, course_id, created_at) VALUES(?,?,?,?)",
                id, studentId, courseId, createdAt);
    }

    @Override
    public int deleteById(Connection c, String id) throws SQLException {
        return exec(c, "DELETE FROM waitlists WHERE id = ?", id);
    }

    @Override
    public int deleteByStudentAndCourse(Connection c, String studentId, String courseId) throws SQLException {
        return exec(c, "DELETE FROM waitlists WHERE student_id = ? AND course_id = ?", studentId, courseId);
    }

    @Override
    public long countAll(Connection c) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM waitlists");
    }
}
