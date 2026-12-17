package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.NotificationDao;
import edu.demo.model.Models.Notification;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** NotificationDao 的 JDBC 实现类。 */
public final class JdbcNotificationDao implements NotificationDao {

    @Override
    public List<Notification> findByUserId(Connection c, String userId, int limit) throws SQLException {
        return rows(c,
                "SELECT * FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT ?",
                r -> new Notification(
                        r.getString("id"), r.getString("user_id"), r.getString("type"),
                        r.getString("title"), r.getString("content"), r.getString("course_id"),
                        r.getBoolean("is_read"), r.getLong("created_at")
                ),
                userId, Math.max(1, Math.min(limit, 50)));
    }

    @Override
    public long countUnread(Connection c, String userId) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE", userId);
    }

    @Override
    public void insert(Connection c, Notification n) throws SQLException {
        exec(c,
                "INSERT INTO notifications(id, user_id, type, title, content, course_id, is_read, created_at) VALUES(?,?,?,?,?,?,?,?)",
                n.id(), n.userId(), n.type(), n.title(), n.content(), n.courseId(), n.isRead(), n.createdAt());
    }

    @Override
    public int markRead(Connection c, String userId, String notificationId) throws SQLException {
        return exec(c, "UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND id = ?", userId, notificationId);
    }

    @Override
    public int markAllRead(Connection c, String userId) throws SQLException {
        return exec(c, "UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND is_read = FALSE", userId);
    }
}
