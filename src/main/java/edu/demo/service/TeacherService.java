package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;

public final class TeacherService {
    private final Transactions db;
    private final UserDao userDao;
    private final TermDao termDao;
    private final CourseDao courseDao;
    private final EnrollmentDao enrollmentDao;
    private final WaitlistDao waitlistDao;
    private final NotificationDao notificationDao;
    private final TeacherActionDao teacherActionDao;

    public TeacherService(Transactions db, UserDao userDao, TermDao termDao,
                          CourseDao courseDao, EnrollmentDao enrollmentDao, WaitlistDao waitlistDao,
                          NotificationDao notificationDao, TeacherActionDao teacherActionDao) {
        this.db = db;
        this.userDao = userDao;
        this.termDao = termDao;
        this.courseDao = courseDao;
        this.enrollmentDao = enrollmentDao;
        this.waitlistDao = waitlistDao;
        this.notificationDao = notificationDao;
        this.teacherActionDao = teacherActionDao;
    }

    public boolean isCourseOwnedByTeacher(String courseId, String teacherId) {
        return db.read(() -> {
            Course course = courseDao.findById(courseId);
            return course != null && teacherId.equals(course.teacherId());
        });
    }

    public boolean courseExists(String courseId) {
        return db.read(() -> courseDao.findById(courseId) != null);
    }

    public Map<String, Object> teacherCourses(String teacherId) {
        return db.read(() -> {
            Term term = termDao.getCurrentTerm();
            List<Course> courses = courseDao.findByTeacherId(teacherId);
            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse();
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse();
            List<CapacityRequest> myRequests = teacherActionDao.findRequestsByTeacher(teacherId);

            List<CourseView> items = new ArrayList<>();
            int totalEnrolled = 0, totalCapacity = 0, totalCredits = 0;
            for (Course course : courses) {
                int enrolled = enrolledCounts.getOrDefault(course.id(), 0);
                int waitCnt = waitlistCounts.getOrDefault(course.id(), 0);
                totalEnrolled += enrolled;
                totalCapacity += course.capacity();
                totalCredits += course.credits();
                items.add(CourseView.of(course, enrolled, waitCnt, null, enrolled < course.minStudents(), null));
            }
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("courseCount", courses.size());
            stats.put("totalCredits", totalCredits);
            stats.put("totalEnrolled", totalEnrolled);
            stats.put("totalCapacity", totalCapacity);
            stats.put("fillRate", totalCapacity == 0 ? 0 : Math.round(totalEnrolled * 100.0 / totalCapacity));
            return Map.of("term", term, "items", items, "stats", stats, "capacityRequests", myRequests);
        });
    }

    public Map<String, Object> teacherCourseRoster(String teacherId, String courseId) {
        return db.read(() -> {
            Course course = courseDao.findById(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacherId.equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "无权查看其他教师所授课程的学生名单。");
            }
            List<CourseRosterStudent> students = enrollmentDao.findRosterByCourseId(courseId);
            Map<String, Integer> majorBreakdown = new LinkedHashMap<>();
            Map<String, Integer> gradeBreakdown = new LinkedHashMap<>();
            for (CourseRosterStudent s : students) {
                String maj = (s.major() == null || s.major().isBlank()) ? "未标注专业" : s.major();
                majorBreakdown.merge(maj, 1, Integer::sum);
                String gr = s.grade() > 0 ? s.grade() + "级" : "未标注年级";
                gradeBreakdown.merge(gr, 1, Integer::sum);
            }
            List<CourseAnnouncement> announcements = teacherActionDao.findAnnouncementsByCourse(courseId);
            return Map.of(
                    "course", course,
                    "enrolledCount", students.size(),
                    "students", students,
                    "majorBreakdown", majorBreakdown,
                    "gradeBreakdown", gradeBreakdown,
                    "announcements", announcements
            );
        });
    }

    public Course teacherUpdateTeachingInfo(String teacherId, String courseId, String gradingPolicy,
                                            String textbook, String contactInfo) {
        return db.write(() -> {
            Course course = courseDao.findByIdForUpdate(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacherId.equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "仅授课教师本人可修改该课程教学说明。");
            }
            courseDao.updateTeachingInfo(courseId, gradingPolicy, textbook, contactInfo);
            return courseDao.findById(courseId);
        });
    }

    public CourseAnnouncement teacherPublishAnnouncement(User teacher, String courseId, String title, String content) {
        return db.write(() -> {
            Course course = courseDao.findByIdForUpdate(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacher.id().equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "仅授课教师本人可发布该课程公告。");
            }
            long now = System.currentTimeMillis();
            CourseAnnouncement ann = new CourseAnnouncement(
                    UUID.randomUUID().toString(), courseId, teacher.id(), teacher.name(), title, content, now);
            teacherActionDao.insertAnnouncement(ann);
            // 向本课程全部已选学生推送站内公告通知
            for (CourseRosterStudent s : enrollmentDao.findRosterByCourseId(courseId)) {
                notificationDao.insert(new Notification(
                        UUID.randomUUID().toString(), s.studentId(), "COURSE_NOTICE",
                        "课程公告：" + course.name(),
                        teacher.name() + "老师发布了《" + title + "》：" + content,
                        courseId, false, now
                ));
            }
            return ann;
        });
    }

    public CapacityRequest teacherCreateCapacityRequest(User teacher, String courseId, int requestedCapacity,
                                                        String requestedLocation, String reason) {
        return db.write(() -> {
            Course course = courseDao.findByIdForUpdate(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacher.id().equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "仅授课教师本人可申请课程扩容。");
            }
            boolean newRoom = requestedLocation != null && !requestedLocation.isBlank()
                    && !requestedLocation.trim().equalsIgnoreCase(course.location());
            if (requestedCapacity < course.capacity() || requestedCapacity > 500 || (requestedCapacity == course.capacity() && !newRoom)) {
                throw new ApiException(400, "invalid_capacity", "扩容请提高容量；仅换教室可保留当前容量（" + course.capacity() + "）且不超过 500。");
            }
            long now = System.currentTimeMillis();
            CapacityRequest req = new CapacityRequest(
                    UUID.randomUUID().toString(), courseId, course.name(), teacher.id(), teacher.name(),
                    course.capacity(), requestedCapacity, newRoom ? requestedLocation.trim() : "",
                    reason, "PENDING", "", now, 0L
            );
            teacherActionDao.insertRequest(req);
            boolean roomOnly = requestedCapacity == course.capacity();
            String change = roomOnly ? "更换至 " + req.requestedLocation()
                    : "容量由 " + course.capacity() + " 扩至 " + requestedCapacity + " 人";
            for (User admin : userDao.search("ADMIN", "ACTIVE", "")) {
                notificationDao.insert(new Notification(
                        UUID.randomUUID().toString(), admin.id(), "REQUEST_RESULT",
                        (roomOnly ? "换教室申请 · " : "扩容申请 · ") + course.name(),
                        teacher.name() + "老师申请将 " + course.id() + " " + change + "。",
                        courseId, false, now
                ));
            }
            return req;
        });
    }
}
