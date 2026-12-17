package edu.demo.model;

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
