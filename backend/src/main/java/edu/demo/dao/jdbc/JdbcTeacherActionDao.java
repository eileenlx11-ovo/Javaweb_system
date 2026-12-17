package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.TeacherActionDao;
import edu.demo.model.Models.CapacityRequest;
import edu.demo.model.Models.CourseAnnouncement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** TeacherActionDao 的 JDBC 实现类。 */
public final class JdbcTeacherActionDao implements TeacherActionDao {

    private static CapacityRequest mapReq(ResultSet r) throws SQLException {
        return new CapacityRequest(
                r.getString("id"), r.getString("course_id"), r.getString("course_name"),
                r.getString("teacher_id"), r.getString("teacher_name"),
                r.getInt("current_capacity"), r.getInt("requested_capacity"),
                r.getString("requested_location"), r.getString("reason"),
                r.getString("status"), r.getString("admin_note"),
                r.getLong("created_at"), r.getLong("reviewed_at")
        );
    }

    private static final String REQ_SELECT =
            "SELECT cr.*, c.name AS course_name, u.name AS teacher_name "
                    + "FROM capacity_requests cr "
                    + "JOIN courses c ON cr.course_id = c.id "
                    + "JOIN users u ON cr.teacher_id = u.id ";

    @Override
    public List<CapacityRequest> findRequestsByTeacher(Connection c, String teacherId) throws SQLException {
        return rows(c, REQ_SELECT + "WHERE cr.teacher_id = ? ORDER BY cr.created_at DESC", JdbcTeacherActionDao::mapReq, teacherId);
    }

    @Override
    public List<CapacityRequest> findAllRequests(Connection c, String status) throws SQLException {
        StringBuilder sql = new StringBuilder(REQ_SELECT + "WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND cr.status = ?");
            params.add(status.toUpperCase());
        }
        sql.append(" ORDER BY CASE cr.status WHEN 'PENDING' THEN 1 ELSE 2 END, cr.created_at DESC");
        return rows(c, sql.toString(), JdbcTeacherActionDao::mapReq, params.toArray());
    }

    @Override
    public CapacityRequest findRequestById(Connection c, String id) throws SQLException {
        return one(c, REQ_SELECT + "WHERE cr.id = ?", JdbcTeacherActionDao::mapReq, id);
    }

    @Override
    public long countPendingRequests(Connection c) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM capacity_requests WHERE status = 'PENDING'");
    }

    @Override
    public void insertRequest(Connection c, CapacityRequest req) throws SQLException {
        exec(c,
                "INSERT INTO capacity_requests(id, course_id, teacher_id, current_capacity, requested_capacity, "
                        + "requested_location, reason, status, admin_note, created_at, reviewed_at) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                req.id(), req.courseId(), req.teacherId(), req.currentCapacity(), req.requestedCapacity(),
                req.requestedLocation(), req.reason(), req.status(), req.adminNote(), req.createdAt(), req.reviewedAt());
    }

    @Override
    public int reviewRequest(Connection c, String id, String status, String adminNote, long reviewedAt) throws SQLException {
        return exec(c,
                "UPDATE capacity_requests SET status = ?, admin_note = ?, reviewed_at = ? WHERE id = ?",
                status, adminNote, reviewedAt, id);
    }

    @Override
    public List<CourseAnnouncement> findAnnouncementsByCourse(Connection c, String courseId) throws SQLException {
        return rows(c,
                "SELECT a.*, u.name AS teacher_name FROM course_announcements a JOIN users u ON a.teacher_id = u.id "
                        + "WHERE a.course_id = ? ORDER BY a.created_at DESC",
                r -> new CourseAnnouncement(
                        r.getString("id"), r.getString("course_id"), r.getString("teacher_id"),
                        r.getString("teacher_name"), r.getString("title"), r.getString("content"),
                        r.getLong("created_at")
                ),
                courseId);
    }

    @Override
    public void insertAnnouncement(Connection c, CourseAnnouncement ann) throws SQLException {
        exec(c,
                "INSERT INTO course_announcements(id, course_id, teacher_id, title, content, created_at) VALUES(?,?,?,?,?,?)",
                ann.id(), ann.courseId(), ann.teacherId(), ann.title(), ann.content(), ann.createdAt());
    }
}
