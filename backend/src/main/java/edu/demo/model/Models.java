package edu.demo.model;

public final class Models {
    private Models() { }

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

    public record Term(
            int id,
            String name,
            int weeks,
            int creditLimit,
            long selectionStart,
            long selectionEnd
    ) {
        public boolean isOpenAt(long now) {
            return now >= selectionStart && now <= selectionEnd;
        }
    }

    public record SelectionBatch(
            String id,
            String name,
            int targetGrade,
            String targetMajor,
            long startTime,
            long endTime
    ) {
        public boolean isOpenAt(long now) {
            return now >= startTime && now <= endTime;
        }
    }

    public record Course(
            String id,
            int termId,
            String name,
            String courseGroup,
            String teacherId,
            String teacher,
            int credits,
            int capacity,
            int minStudents,
            String category,
            int day,
            int startPeriod,
            int endPeriod,
            String location,
            String description,
            String gradingPolicy,
            String textbook,
            String contactInfo
    ) {
        public boolean overlaps(Course other) {
            return day == other.day && startPeriod <= other.endPeriod && other.startPeriod <= endPeriod;
        }

        /** 没有课程组代码的独立课程只能按教学班编号识别。 */
        public boolean sameSubject(Course other) {
            return termId == other.termId && (id.equals(other.id)
                    || (courseGroup != null && !courseGroup.isBlank() && courseGroup.equals(other.courseGroup)));
        }
    }

    public record StudyPlanItem(
            String id,
            String major,
            int grade,
            String courseGroup,
            String courseName,
            String courseType,
            int credits,
            String recommendedTerm,
            String module
    ) { }

    public record CompletedCourse(
            String studentId,
            String courseGroup,
            String courseName,
            int credits,
            int score,
            String termName
    ) { }

    public record FavoriteRecord(
            String studentId,
            String courseId,
            boolean inPlan,
            boolean watchSeat,
            long createdAt
    ) { }

    public record Enrollment(
            String id,
            Course course,
            long createdAt
    ) { }

    public record WaitlistEntry(
            String id,
            String studentId,
            String courseId,
            Course course,
            int position,
            long createdAt
    ) { }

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

    public record CourseAnnouncement(
            String id,
            String courseId,
            String teacherId,
            String teacherName,
            String title,
            String content,
            long createdAt
    ) { }

    public record Identity(
            User user,
            String csrfToken,
            long expiresAt,
            String tokenHash,
            String rememberHash
    ) { }

    public record OperationLog(
            long id,
            long createdAt,
            String operatorId,
            String operatorName,
            String operatorRole,
            String action,
            String httpMethod,
            String requestUri,
            String clientIp,
            int statusCode,
            String result,
            long durationMs,
            String detail
    ) { }
}
