package edu.demo.model;

public record WaitlistEntry(
        String id,
        String studentId,
        String courseId,
        Course course,
        int position,
        long createdAt
) { }
