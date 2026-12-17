package edu.demo.dao;

import edu.demo.model.Notification;
import java.util.List;

/** 站内消息与余量提醒数据访问接口。 */
public interface NotificationDao {
    List<Notification> findByUserId(String userId, int limit);

    long countUnread(String userId);

    void insert(Notification notification);

    int markRead(String userId, String notificationId);

    int markAllRead(String userId);
}
