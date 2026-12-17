package edu.demo.model;

public record CompletedCourse(
        String studentId,
        String courseGroup,
        String courseName,
        int credits,
        int score,
        String termName
) { }
