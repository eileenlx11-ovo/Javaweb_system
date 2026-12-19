package edu.demo.model;

import java.util.List;

/** Gson 省略空的扩展字段，目录、详情、教师页各自保留原来的 JSON 字段。 */
public record CourseView(
        String id, String name, String courseGroup, String teacherId, String teacher,
        int credits, int capacity, int minStudents, int enrolledCount, int remainingSeats,
        int waitlistCount, String category, int day, int startPeriod, int endPeriod,
        String location, String description, String gradingPolicy, String textbook, String contactInfo,
        boolean selected, boolean favorited, boolean inDraft, boolean watchSeat, boolean waitlisted,
        String planType, boolean completed, boolean full, boolean available, String reason, SelectionDecision.Code reasonCode,
        Boolean canWait, Boolean underMinimum, List<CourseAnnouncement> announcements) {

    public record StudentState(boolean selected, FavoriteRecord favorite, boolean waitlisted,
                               String planType, boolean completed, SelectionDecision decision, Boolean canWait) {}

    public static CourseView summary(Course course, int enrolled, int waiting) {
        return of(course, enrolled, waiting, null, null, null);
    }

    public static CourseView of(Course c, int enrolled, int waiting, StudentState state,
                                Boolean underMinimum, List<CourseAnnouncement> announcements) {
        var fav = state == null ? null : state.favorite();
        var decision = state == null ? SelectionDecision.AVAILABLE : state.decision();
        return new CourseView(c.id(), c.name(), c.courseGroup(), c.teacherId(), c.teacher(),
                c.credits(), c.capacity(), c.minStudents(), enrolled, Math.max(0, c.capacity() - enrolled),
                waiting, c.category(), c.day(), c.startPeriod(), c.endPeriod(), c.location(),
                c.description(), c.gradingPolicy(), c.textbook(), c.contactInfo(),
                state != null && state.selected(), fav != null, fav != null && fav.inDraft(),
                fav != null && fav.watchSeat(), state != null && state.waitlisted(),
                state == null ? "" : state.planType(), state != null && state.completed(),
                enrolled >= c.capacity(), decision.allowed(), decision.message(),
                state == null ? null : decision.code(), state == null ? null : state.canWait(),
                underMinimum, announcements == null ? null : List.copyOf(announcements));
    }
}
