package edu.demo.model;

public record User(
        String id,
        String username,
        String name,
        String role,
        String status,
        String department,
        int grade,
        String major,
        long createdAt
) {
    public boolean isActive() { return "ACTIVE".equals(status); }
    public boolean isAdmin() { return "ADMIN".equals(role); }
    public boolean isTeacher() { return "TEACHER".equals(role); }
    public boolean isStudent() { return "STUDENT".equals(role); }
}
