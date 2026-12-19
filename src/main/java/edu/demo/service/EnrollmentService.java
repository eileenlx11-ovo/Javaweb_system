package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;
import static edu.demo.service.SelectionRules.*;

public final class EnrollmentService {
    private final Transactions db;
    private final UserDao userDao;
    private final TermDao termDao;
    private final CourseDao courseDao;
    private final EnrollmentDao enrollmentDao;
    private final FavoriteDao favoriteDao;
    private final WaitlistDao waitlistDao;
    private final NotificationDao notificationDao;
    private final SelectionRules rules;

    public EnrollmentService(Transactions db, UserDao userDao, TermDao termDao,
                             CourseDao courseDao, EnrollmentDao enrollmentDao, FavoriteDao favoriteDao,
                             WaitlistDao waitlistDao, NotificationDao notificationDao, SelectionRules rules) {
        this.db = db;
        this.userDao = userDao;
        this.termDao = termDao;
        this.courseDao = courseDao;
        this.enrollmentDao = enrollmentDao;
        this.favoriteDao = favoriteDao;
        this.waitlistDao = waitlistDao;
        this.notificationDao = notificationDao;
        this.rules = rules;
    }

    public static String etag(long revision) {
        return "\"" + revision + "\"";
    }

    private static void precondition(String value, long revision) {
        if (value == null) throw new ApiException(428, "version_required", "请先刷新我的课程，再确认操作。");
        if (!value.equals(etag(revision))) throw new ApiException(412, "stale_version", "选课记录已发生变化，请刷新后重新确认。");
    }

    public EnrollmentList listEnrollments(String studentId) {
        // 共享锁保证 revision 与课表属于同一次提交，不阻塞其他读者。
        return db.read(() -> {
            long revision = userDao.sharedRevision(studentId);
            long now = System.currentTimeMillis();
            User student = activeStudent(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(studentId);
            List<WaitlistEntry> waitlists = waitlistDao.findByStudentId(studentId);

            List<Course> draftCourses = favoriteDao.findDrafts(studentId);

            return new EnrollmentList(selected, waitlists, draftCourses,
                    summary(selected, term, win, favMap.size(), waitlists.size(), draftCourses.size()), term, revision);
        });
    }

    /**
     * 写事务按编号升序先锁教学班，再锁涉及的学生。换课一次锁齐新旧班，释放名额时
     * 提前纳入候补与提醒接收者，避免两笔递补反向持有学生锁。实际递补仍按入队顺序。
     */
    private Map<String,Course> lockSeats(Collection<String> courseIds, Collection<String> releasing,
                                         String studentId, boolean includeRoster) {
        termDao.shareRules();
        Map<String,Course> locked = new HashMap<>();
        for (String id : new TreeSet<>(courseIds)) locked.put(id, courseDao.findByIdForUpdate(id));
        Set<String> users = new TreeSet<>();
        if (studentId != null) users.add(studentId);
        for (String id : releasing) {
            for (var entry : waitlistDao.findByCourseId(id)) users.add(entry.studentId());
            users.addAll(favoriteDao.findWatchersByCourseId(id));
            if (includeRoster) {
                for (var row : enrollmentDao.findRosterByCourseId(id)) users.add(row.studentId());
                users.addAll(favoriteDao.findDraftStudentIds(id));
            }
        }
        for (String id : users) userDao.getRevision(id, true);
        return locked;
    }

    Course lockForCourseChange(String id) {
        return lockSeats(List.of(id), List.of(id), null, true).get(id);
    }

    Course lockForEnrollment(String studentId, String courseId) {
        return lockSeats(List.of(courseId), List.of(), studentId, false).get(courseId);
    }

    private User activeStudent(String id) {
        User user = userDao.findById(id);
        if (user == null || !user.isActive())
            throw new ApiException(403, "account_disabled", "该账号已被管理员禁用，请联系管理员。");
        if (!user.isStudent()) throw new ApiException(403, "role_forbidden", "仅学生可执行此操作。");
        return user;
    }

    public Enrollment saveEnrollment(String studentId, String enrollmentId, String courseId, String ifMatch) {
        return db.write(() -> {
            Course target;
            if (enrollmentId == null) {
                target = lockForEnrollment(studentId, courseId);
            } else {
                // 预读仅用于确定锁集合，拿锁后重新核对版本和归属。
                precondition(ifMatch, userDao.getRevision(studentId, false));
                String old = owned(enrollmentDao.findByStudentId(studentId), enrollmentId).course().id();
                target = lockSeats(List.of(old, courseId), List.of(old), studentId, false).get(courseId);
                precondition(ifMatch, userDao.getRevision(studentId, false));
            }
            long now = System.currentTimeMillis();
            User student = activeStudent(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            if (!win.open()) {
                throw new ApiException(409, "selection_closed", win.closedReason() + "，暂无法选课。");
            }
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            long createdAt = now;
            String droppedCourseId = null;
            if (enrollmentId != null) {
                Enrollment original = owned(selected, enrollmentId);
                if (original.course().id().equals(courseId)) return original;
                droppedCourseId = original.course().id();
                createdAt = original.createdAt();
                selected.remove(original);
            }
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在，请刷新课程列表。");
            int enrolledCount = (int) enrollmentDao.countByCourseId(courseId);
            Set<String> completedGroups = rules.passedGroups(studentId);

            var decision = checkSelectable(target, selected, term, win, completedGroups, enrolledCount);
            if (!decision.allowed()) {
                String code = decision.code() == SelectionDecision.Code.COURSE_FULL ? "course_full" : "selection_conflict";
                throw new ApiException(409, code, decision.message());
            }
            String id = enrollmentId == null ? UUID.randomUUID().toString() : enrollmentId;
            if (enrollmentId == null) {
                enrollmentDao.insert(id, studentId, courseId, now);
            } else {
                enrollmentDao.updateCourse(id, studentId, courseId);
            }
            finishEnrollment(studentId, target);

            if (droppedCourseId != null) {
                onSeatFreed(droppedCourseId, term, now);
            }
            return new Enrollment(id, target, createdAt);
        });
    }

    public String deleteEnrollment(String studentId, String enrollmentId, String ifMatch) {
        return db.write(() -> {
            precondition(ifMatch, userDao.getRevision(studentId, false));
            List<Enrollment> before = enrollmentDao.findByStudentId(studentId);
            List<String> affected = enrollmentId == null ? before.stream().map(e -> e.course().id()).toList()
                    : List.of(owned(before, enrollmentId).course().id());
            lockSeats(affected, affected, studentId, false);
            long now = System.currentTimeMillis();
            precondition(ifMatch, userDao.getRevision(studentId, false));
            User student = activeStudent(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            if (!win.open()) {
                throw new ApiException(409, "selection_closed", win.closedReason() + "，暂无法退课。");
            }
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            List<String> freedCourseIds = new ArrayList<>();
            int changed;
            if (enrollmentId != null) {
                Enrollment target = owned(selected, enrollmentId);
                freedCourseIds.add(target.course().id());
                changed = enrollmentDao.deleteById(studentId, enrollmentId);
            } else {
                for (Enrollment e : selected) freedCourseIds.add(e.course().id());
                changed = enrollmentDao.deleteAllByStudentId(studentId);
            }
            if (changed > 0) userDao.incrementRevision(studentId);

            int promoted = 0;
            for (String cid : freedCourseIds) {
                if (onSeatFreed(cid, term, now)) promoted++;
            }
            return promoted > 0 ? "退课成功，已自动为 " + promoted + " 位候补同学递补名额。" : "退课成功，并已向关注余量的同学发送空位提醒。";
        });
    }

    /** 释放名额时：先尝试自动递补候补队列并发送通知；若仍有空余名额，向所有开启余量监听的同学发送捡漏提醒。 */
    boolean onSeatFreed(String courseId, Term term, long now) {
        Course course = courseDao.findById(courseId);
        if (course == null) return false;
        boolean promoted = false;
        if (enrollmentDao.countByCourseId(courseId) < course.capacity()) {
            List<WaitlistEntry> queue = waitlistDao.findByCourseId(courseId);
            for (WaitlistEntry entry : queue) {
                User student = userDao.findById(entry.studentId());
                if (student == null || !student.isActive() || !student.isStudent()) {
                    waitlistDao.deleteById(entry.id());
                    continue;
                }
                List<Enrollment> studentSelected = enrollmentDao.findByStudentId(entry.studentId());
                WindowCheck window = rules.resolveWindow(student, term, now);
                if (!checkSelectable(course, studentSelected,term,window,rules.passedGroups(student.id()),0).allowed()) continue;
                enrollmentDao.insert(UUID.randomUUID().toString(), entry.studentId(), courseId, now);
                finishEnrollment(entry.studentId(), course);
                notificationDao.insert(new Notification(
                        UUID.randomUUID().toString(), entry.studentId(), "WAITLIST_PROMOTED",
                        "候补成功：" + course.name(),
                        "您候补的课程“" + course.id() + " " + course.name() + "”已有可用名额，系统已为您完成候补递补。",
                        courseId, false, now
                ));
                promoted = true;
                break;
            }
        }
        // 若当前仍有空余名额，提醒所有开启 watch_seat 的同学
        if (!promoted && enrollmentDao.countByCourseId(courseId) < course.capacity()) {
            List<String> watchers = favoriteDao.findWatchersByCourseId(courseId);
            for (String watcherId : watchers) {
                notificationDao.insert(new Notification(
                        UUID.randomUUID().toString(), watcherId, "SEAT_OPEN",
                        "空位捡漏提醒：" + course.name(),
                        "您关注的课程“" + course.id() + " " + course.name() + "（" + course.teacher() + "）”刚释放了名额，请尽快前往选课大厅选修！",
                        courseId, false, now
                ));
            }
        }
        return promoted;
    }
    /** 正式选上后，本课程的预选及平行班候补都结束。保留收藏和独立的余量提醒。 */
    void finishEnrollment(String studentId, Course course) {
        for (Course draft : favoriteDao.findDrafts(studentId)) {
            if (course.sameSubject(draft)) favoriteDao.removeDraft(studentId, draft.id());
        }
        for (WaitlistEntry queued : waitlistDao.findByStudentId(studentId)) {
            if (course.sameSubject(queued.course())) waitlistDao.deleteById(queued.id());
        }
        userDao.incrementRevision(studentId);
    }

    public record FavoriteChange(boolean created, boolean inDraft, boolean watchSeat) {}

    public FavoriteChange upsertFavorite(String studentId, String courseId, Boolean draft, Boolean watch,
                                         String previousCourseId) {
        return db.write(() -> {
            // 与选课、调课、候补递补使用同一事务顺序，两个窗口不能同时抢占同一门课的预选位置。
            Course target = courseDao.findByIdForUpdate(courseId);
            userDao.getRevision(studentId, true);
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在。");
            FavoriteRecord old = favoriteDao.findMapByStudentId(studentId).get(courseId);
            boolean inDraft = draft != null ? draft : old != null && old.inDraft();
            boolean watchSeat = watch != null ? watch : old != null && old.watchSeat();
            if (!previousCourseId.isEmpty() && !Boolean.TRUE.equals(draft))
                throw new ApiException(400, "invalid_draft", "换班时请明确选择新教学班。");

            if (inDraft) {
                // 预选只限制同课重复。不同课即使时间相同，也可放入课表比较。
                for (Enrollment enrolled : enrollmentDao.findByStudentId(studentId)) {
                    if (target.sameSubject(enrolled.course()))
                        throw new ApiException(409, "subject_enrolled", "已正式选中 " + enrolled.course().id() + "，请在已选课程中换班。");
                }
                Course peer = favoriteDao.findDrafts(studentId).stream()
                        .filter(item -> target.sameSubject(item) && !item.id().equals(courseId))
                        .findFirst().orElse(null);
                if (peer != null && previousCourseId.isEmpty())
                    throw new ApiException(409, "subject_draft", "已预选 " + peer.id() + "，同一门课只能预选一个班。请确认是否换班。");
                if (!previousCourseId.isEmpty() && (peer == null || !previousCourseId.equals(peer.id())))
                    throw new ApiException(409, "draft_changed", "原预选班已改变，请核对最新课表后再换班。");
                if (peer != null) favoriteDao.removeDraft(studentId, peer.id());
            }
            favoriteDao.upsert(studentId, courseId, inDraft, watchSeat, System.currentTimeMillis());
            return new FavoriteChange(old == null, inDraft, watchSeat);
        });
    }

    public void removeFavorite(String studentId, String courseId) {
        db.write(() -> {
            userDao.getRevision(studentId, true);
            favoriteDao.delete(studentId, courseId);
            return null;
        });
    }

    public WaitlistEntry joinWaitlist(String studentId, String courseId) {
        return db.write(() -> {
            Course course = lockForEnrollment(studentId, courseId);
            long now = System.currentTimeMillis();
            User student = activeStudent(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            if (!win.open()) throw new ApiException(409, "selection_closed", win.closedReason() + "，无法加入候补。");
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            var decision = checkSelectable(course, selected, term, win, rules.passedGroups(studentId), 0);
            if (!decision.allowed()) throw new ApiException(409,"selection_conflict",decision.message());
            int enrolled = (int) enrollmentDao.countByCourseId(courseId);
            if (enrolled < course.capacity()) {
                throw new ApiException(409, "seats_available", "该课程仍有剩余名额，请直接选课。");
            }
            for (WaitlistEntry queued : waitlistDao.findByStudentId(studentId)) {
                if (course.sameSubject(queued.course()))
                    throw new ApiException(409, "already_waitlisted", "已候补 " + queued.courseId() + "，同一门课只能候补一个班。");
            }
            String id = UUID.randomUUID().toString();
            waitlistDao.insert(id, studentId, courseId, now);
            int pos = waitlistDao.findByCourseId(courseId).stream().filter(e -> id.equals(e.id()))
                    .findFirst().orElseThrow().position();
            return new WaitlistEntry(id, studentId, courseId, course, pos, now);
        });
    }

    public void leaveWaitlist(String studentId, String courseId) {
        db.write(() -> {
            lockForEnrollment(studentId, courseId);
            waitlistDao.deleteByStudentAndCourse(studentId, courseId);
            return null;
        });
    }
}
