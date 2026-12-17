package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.FavoriteDao;
import edu.demo.model.Models.FavoriteRecord;
import edu.demo.model.Models.Course;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** FavoriteDao 的 JDBC 实现类。 */
public final class JdbcFavoriteDao implements FavoriteDao {

    @Override
    public Map<String, FavoriteRecord> findMapByStudentId(Connection c, String studentId) throws SQLException {
        Map<String, FavoriteRecord> map = new LinkedHashMap<>();
        rows(c,
                "SELECT student_id, course_id, in_plan, watch_seat, created_at FROM favorites WHERE student_id = ? ORDER BY created_at DESC",
                r -> {
                    FavoriteRecord rec = new FavoriteRecord(
                            r.getString("student_id"),
                            r.getString("course_id"),
                            r.getBoolean("in_plan"),
                            r.getBoolean("watch_seat"),
                            r.getLong("created_at")
                    );
                    map.put(rec.courseId(), rec);
                    return rec;
                },
                studentId);
        return map;
    }

    @Override
    public List<Course> findDrafts(Connection c, String studentId) throws SQLException {
        return rows(c, "SELECT t.* FROM favorites f JOIN courses t ON t.id=f.course_id "
                + "WHERE f.student_id=? AND f.in_plan ORDER BY f.created_at DESC, f.course_id",
                JdbcCourseDao::mapCourse, studentId);
    }

    @Override
    public int removeFromPlan(Connection c, String studentId, String courseId) throws SQLException {
        return exec(c, "UPDATE favorites SET in_plan=FALSE WHERE student_id=? AND course_id=? AND in_plan",
                studentId, courseId);
    }

    @Override
    public List<String> findWatchersByCourseId(Connection c, String courseId) throws SQLException {
        return rows(c,
                "SELECT student_id FROM favorites WHERE course_id = ? AND watch_seat = TRUE",
                r -> r.getString("student_id"),
                courseId);
    }

    @Override
    public void upsert(Connection c, String studentId, String courseId, boolean inPlan, boolean watchSeat, long createdAt) throws SQLException {
        exec(c,
                "MERGE INTO favorites(student_id, course_id, in_plan, watch_seat, created_at) KEY(student_id, course_id) VALUES(?,?,?,?,?)",
                studentId, courseId, inPlan, watchSeat, createdAt);
    }

    @Override
    public int updateOptions(Connection c, String studentId, String courseId, boolean inPlan, boolean watchSeat) throws SQLException {
        return exec(c,
                "UPDATE favorites SET in_plan = ?, watch_seat = ? WHERE student_id = ? AND course_id = ?",
                inPlan, watchSeat, studentId, courseId);
    }

    @Override
    public int delete(Connection c, String studentId, String courseId) throws SQLException {
        return exec(c, "DELETE FROM favorites WHERE student_id = ? AND course_id = ?", studentId, courseId);
    }
}
