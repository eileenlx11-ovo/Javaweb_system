package edu.demo.model;

public record Notification(
        String id,
        String userId,
        String type,
        String title,
        String content,
        String courseId,
        boolean isRead,
        long createdAt
) { }
