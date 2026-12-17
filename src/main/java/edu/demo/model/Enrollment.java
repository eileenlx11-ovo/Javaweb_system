package edu.demo.model;

public record Enrollment(
        String id,
        Course course,
        long createdAt
) { }
