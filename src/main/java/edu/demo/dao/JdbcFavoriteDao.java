package edu.demo.dao;

import edu.demo.model.FavoriteRecord;
import edu.demo.model.Course;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** FavoriteDao 的 JDBC 实现类。 */
public final class JdbcFavoriteDao extends JdbcDao implements FavoriteDao {
    public JdbcFavoriteDao(TransactionManager tx) { super(tx); }

    @Override
    public Map<String, FavoriteRecord> findMapByStudentId(String studentId) {
        Map<String, FavoriteRecord> map = new LinkedHashMap<>();
        rows(
                "SELECT student_id, course_id, in_draft, watch_seat, created_at FROM favorites WHERE student_id = ? ORDER BY created_at DESC",
                r -> {
                    FavoriteRecord rec = new FavoriteRecord(
                            r.getString("student_id"),
                            r.getString("course_id"),
                            r.getBoolean("in_draft"),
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
    public List<String> findDraftStudentIds(String courseId) {
        return rows("SELECT student_id FROM favorites WHERE course_id=? AND in_draft", r -> r.getString(1), courseId);
    }

    @Override
    public List<Course> findDrafts(String studentId) {
        return rows("SELECT t.* FROM favorites f JOIN courses t ON t.id=f.course_id "
                + "WHERE f.student_id=? AND f.in_draft ORDER BY f.created_at DESC, f.course_id",
                JdbcCourseDao::mapCourse, studentId);
    }

    @Override
    public int removeDraft(String studentId, String courseId) {
        return exec("UPDATE favorites SET in_draft=FALSE WHERE student_id=? AND course_id=? AND in_draft",
                studentId, courseId);
    }

    @Override
    public List<String> findWatchersByCourseId(String courseId) {
        return rows(
                "SELECT student_id FROM favorites WHERE course_id = ? AND watch_seat = TRUE",
                r -> r.getString("student_id"),
                courseId);
    }

    @Override
    public void upsert(String studentId, String courseId, boolean inDraft, boolean watchSeat, long createdAt) {
        exec(
                "INSERT INTO favorites(student_id, course_id, in_draft, watch_seat, created_at) VALUES(?,?,?,?,?)"
                        + " ON DUPLICATE KEY UPDATE in_draft=?, watch_seat=?",
                studentId, courseId, inDraft, watchSeat, createdAt, inDraft, watchSeat);
    }

    @Override
    public int delete(String studentId, String courseId) {
        return exec("DELETE FROM favorites WHERE student_id = ? AND course_id = ?", studentId, courseId);
    }
}
