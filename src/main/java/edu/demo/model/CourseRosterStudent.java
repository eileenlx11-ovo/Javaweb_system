package edu.demo.model;

public record CourseRosterStudent(
        String enrollmentId,
        String studentId,
        String username,
        String name,
        String department,
        int grade,
        String major,
        long enrolledAt
) { }
