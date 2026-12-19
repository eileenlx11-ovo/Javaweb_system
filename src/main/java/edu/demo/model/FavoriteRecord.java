package edu.demo.model;

public record FavoriteRecord(
        String studentId,
        String courseId,
        boolean inDraft,
        boolean watchSeat,
        long createdAt
) { }
