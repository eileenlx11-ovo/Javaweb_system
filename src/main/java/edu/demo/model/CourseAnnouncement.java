package edu.demo.model;

public record CourseAnnouncement(
        String id,
        String courseId,
        String teacherId,
        String teacherName,
        String title,
        String content,
        long createdAt
) { }
