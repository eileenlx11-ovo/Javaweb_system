package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;

public final class NotificationService {
    private final Transactions db;
    private final NotificationDao notificationDao;

    public NotificationService(Transactions db, NotificationDao notificationDao) {
        this.db = db;
        this.notificationDao = notificationDao;
    }

    public Map<String, Object> listNotifications(String userId) {
        return db.read(() -> {
            List<Notification> items = notificationDao.findByUserId(userId, 30);
            long unread = notificationDao.countUnread(userId);
            return Map.of("items", items, "unreadCount", unread);
        });
    }

    public void markNotificationRead(String userId, String id) {
        db.write(() -> {
            if (notificationDao.markRead(userId,id) == 0) throw new ApiException(404,"notification_missing","通知不存在。");
            return null;
        });
    }

    public void markAllNotificationsRead(String userId) {
        db.write(() -> {
            notificationDao.markAllRead(userId);
            return null;
        });
    }
}
