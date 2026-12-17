package edu.demo.model;

public record CapacityRequest(
        String id,
        String courseId,
        String courseName,
        String teacherId,
        String teacherName,
        int currentCapacity,
        int requestedCapacity,
        String requestedLocation,
        String reason,
        String status,
        String adminNote,
        long createdAt,
        long reviewedAt
) { }
