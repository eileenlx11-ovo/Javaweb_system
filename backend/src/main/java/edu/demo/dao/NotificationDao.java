package edu.demo.dao;

import edu.demo.model.Models.Notification;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 站内消息与余量提醒数据访问接口。 */
public interface NotificationDao {
    List<Notification> findByUserId(Connection c, String userId, int limit) throws SQLException;

    long countUnread(Connection c, String userId) throws SQLException;

    void insert(Connection c, Notification notification) throws SQLException;

    int markRead(Connection c, String userId, String notificationId) throws SQLException;

    int markAllRead(Connection c, String userId) throws SQLException;
}
