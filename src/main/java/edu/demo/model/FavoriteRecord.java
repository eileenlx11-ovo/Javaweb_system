package edu.demo.model;

public record FavoriteRecord(
        String studentId,
        String courseId,
        boolean inPlan,
        boolean watchSeat,
        long createdAt
) { }
