package edu.demo.dao;

import edu.demo.model.Notification;
import java.util.List;

/** NotificationDao 的 JDBC 实现类。 */
public final class JdbcNotificationDao extends JdbcDao implements NotificationDao {
    public JdbcNotificationDao(TransactionManager tx) { super(tx); }

    @Override
    public List<Notification> findByUserId(String userId, int limit) {
        return rows(
                "SELECT * FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT ?",
                r -> new Notification(
                        r.getString("id"), r.getString("user_id"), r.getString("type"),
                        r.getString("title"), r.getString("content"), r.getString("course_id"),
                        r.getBoolean("is_read"), r.getLong("created_at")
                ),
                userId, Math.max(1, Math.min(limit, 50)));
    }

    @Override
    public long countUnread(String userId) {
        return scalar("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE", userId);
    }

    @Override
    public void insert(Notification n) {
        exec(
                "INSERT INTO notifications(id, user_id, type, title, content, course_id, is_read, created_at) VALUES(?,?,?,?,?,?,?,?)",
                n.id(), n.userId(), n.type(), n.title(), n.content(), n.courseId(), n.isRead(), n.createdAt());
    }

    @Override
    public int markRead(String userId, String notificationId) {
        return exec("UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND id = ?", userId, notificationId);
    }

    @Override
    public int markAllRead(String userId) {
        return exec("UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND is_read = FALSE", userId);
    }
}
