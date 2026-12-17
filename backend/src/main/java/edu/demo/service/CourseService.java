package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.Models.*;
import edu.demo.util.ApiException;
import edu.demo.util.AcademicCalendar;
import edu.demo.util.Database;
import edu.demo.util.PasswordUtil;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

/** 选课、培养计划、分批次开放、余量提醒、教师授课与教务管理业务服务（全部通过 DAO 接口访问数据库）。 */
public final class CourseService {
    private final Database db;
    private final UserDao userDao;
    private final SessionDao sessionDao;
    private final TermDao termDao;
    private final BatchDao batchDao;
    private final CourseDao courseDao;
    private final StudyPlanDao studyPlanDao;
    private final EnrollmentDao enrollmentDao;
    private final FavoriteDao favoriteDao;
    private final WaitlistDao waitlistDao;
    private final NotificationDao notificationDao;
    private final TeacherActionDao teacherActionDao;
    private final OperationLogDao logDao;

    public CourseService(Database db, UserDao userDao, SessionDao sessionDao, TermDao termDao,
                         BatchDao batchDao, CourseDao courseDao, StudyPlanDao studyPlanDao,
                         EnrollmentDao enrollmentDao, FavoriteDao favoriteDao, WaitlistDao waitlistDao,
                         NotificationDao notificationDao, TeacherActionDao teacherActionDao,
                         OperationLogDao logDao) {
        this.db = db;
        this.userDao = userDao;
        this.sessionDao = sessionDao;
        this.termDao = termDao;
        this.batchDao = batchDao;
        this.courseDao = courseDao;
        this.studyPlanDao = studyPlanDao;
        this.enrollmentDao = enrollmentDao;
        this.favoriteDao = favoriteDao;
        this.waitlistDao = waitlistDao;
        this.notificationDao = notificationDao;
        this.teacherActionDao = teacherActionDao;
        this.logDao = logDao;
    }

    public static String etag(long revision) {
        return "\"" + revision + "\"";
    }

    private static void precondition(String value, long revision) {
        if (value == null) throw new ApiException(428, "version_required", "请先刷新我的课程，再确认操作。");
        if (!value.equals(etag(revision))) throw new ApiException(412, "stale_version", "选课记录已发生变化，请刷新后重新确认。");
    }

    private static Enrollment owned(List<Enrollment> selected, String id) {
        return selected.stream()
                .filter(e -> e.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ApiException(404, "enrollment_missing", "选课记录不存在，请刷新我的课程。"));
    }

    private static int totalCredits(List<Enrollment> selected) {
        return selected.stream().mapToInt(e -> e.course().credits()).sum();
    }

    private record WindowCheck(boolean open, String batchName, long startTime, long endTime, String closedReason) { }

    private WindowCheck resolveWindow(Connection c, User student, Term term, long now) throws SQLException {
        List<SelectionBatch> all = batchDao.findAll(c);
        if (!AcademicCalendar.activeGrade(student.grade(), term))
            return new WindowCheck(false, "非在校年级", 0, 0, "本轮面向在校四年制本科生，您的年级不参加本轮选课");
        List<SelectionBatch> matched = new ArrayList<>();
        for (SelectionBatch b : all) {
            boolean gradeOk = b.targetGrade() == 0 || b.targetGrade() == student.grade();
            boolean majorOk = b.targetMajor() == null || b.targetMajor().isBlank()
                    || b.targetMajor().equalsIgnoreCase(student.major());
            long start = Math.max(term.selectionStart(), b.startTime());
            long end = Math.min(term.selectionEnd(), b.endTime());
            if (gradeOk && majorOk && start <= end) matched.add(new SelectionBatch(b.id(),b.name(),b.targetGrade(),b.targetMajor(),start,end));
        }
        if (matched.isEmpty()) {
            if (!all.isEmpty()) return new WindowCheck(false, "暂无适用批次", 0, 0, "尚未安排适合您年级和专业的选课批次");
            boolean open = term.isOpenAt(now);
            String reason = open ? "" : (now < term.selectionStart() ? "当前未到选课开放时间" : "本学期选课时间已结束");
            return new WindowCheck(open, term.name(), term.selectionStart(), term.selectionEnd(), reason);
        }
        for (SelectionBatch b : matched) {
            if (b.isOpenAt(now)) {
                return new WindowCheck(true, b.name(), b.startTime(), b.endTime(), "");
            }
        }
        // 找到最近即将开放的批次，否则取最后一个
        SelectionBatch upcoming = matched.stream().filter(b -> b.startTime() > now)
                .min(Comparator.comparingLong(SelectionBatch::startTime)).orElse(matched.get(matched.size() - 1));
        String reason = now < upcoming.startTime()
                ? "您所在的【" + upcoming.name() + "】尚未开放"
                : "您所在的【" + upcoming.name() + "】已结束";
        return new WindowCheck(false, upcoming.name(), upcoming.startTime(), upcoming.endTime(), reason);
    }

    private static String checkSelectable(Course candidate, List<Enrollment> selected, Term term,
                                          WindowCheck win, Set<String> completedGroups,
                                          int enrolledCount) {
        if (!win.open()) return win.closedReason();
        if (candidate.courseGroup() != null && !candidate.courseGroup().isBlank()
                && completedGroups.contains(candidate.courseGroup())) {
            return "该课程已在历史学期修读通过";
        }
        for (Enrollment enrollment : selected) {
            if (enrollment.course().id().equals(candidate.id())) return "已选此课程";
            if (candidate.sameSubject(enrollment.course())) {
                return "已选修同课程（" + enrollment.course().id() + " " + enrollment.course().teacher() + "班）";
            }
            if (candidate.overlaps(enrollment.course())) return "与“" + enrollment.course().name() + "”上课时间冲突";
        }
        if (totalCredits(selected) + candidate.credits() > term.creditLimit()) {
            return "超过本学期 " + term.creditLimit() + " 学分上限";
        }
        if (enrolledCount >= candidate.capacity()) {
            return "课程名额已满（可查看同课其他教师或加入候补）";
        }
        return "";
    }

    private static Map<String, Object> courseView(Course course, int enrolledCount, int waitlistCount,
                                                  boolean selected, FavoriteRecord fav, boolean waitlisted,
                                                  String planType, boolean completed, String reason) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", course.id());
        row.put("name", course.name());
        row.put("courseGroup", course.courseGroup());
        row.put("teacherId", course.teacherId());
        row.put("teacher", course.teacher());
        row.put("credits", course.credits());
        row.put("capacity", course.capacity());
        row.put("minStudents", course.minStudents());
        row.put("enrolledCount", enrolledCount);
        row.put("remainingSeats", Math.max(0, course.capacity() - enrolledCount));
        row.put("waitlistCount", waitlistCount);
        row.put("category", course.category());
        row.put("day", course.day());
        row.put("startPeriod", course.startPeriod());
        row.put("endPeriod", course.endPeriod());
        row.put("location", course.location());
        row.put("description", course.description());
        row.put("gradingPolicy", course.gradingPolicy());
        row.put("textbook", course.textbook());
        row.put("contactInfo", course.contactInfo());
        row.put("selected", selected);
        row.put("favorited", fav != null);
        row.put("inPlan", fav != null && fav.inPlan());
        row.put("watchSeat", fav != null && fav.watchSeat());
        row.put("waitlisted", waitlisted);
        row.put("planType", planType == null ? "" : planType);
        row.put("completed", completed);
        row.put("full", enrolledCount >= course.capacity());
        row.put("available", reason.isEmpty());
        row.put("reason", reason);
        return row;
    }

    // ==================== 公共门户信息（登录页展示） ====================

    public Map<String, Object> publicPortal() throws SQLException {
        return db.read(c -> {
            Term term = termDao.getCurrentTerm(c);
            long now = System.currentTimeMillis();
            List<SelectionBatch> batches = batchDao.findAll(c).stream()
                    .filter(b -> b.targetGrade() == 0 || AcademicCalendar.activeGrade(b.targetGrade(), term))
                    .filter(b -> b.endTime() >= term.selectionStart() && b.startTime() <= term.selectionEnd())
                    .map(b -> new SelectionBatch(b.id(), b.name(), b.targetGrade(), b.targetMajor(),
                            Math.max(b.startTime(),term.selectionStart()), Math.min(b.endTime(),term.selectionEnd()))).toList();
            List<Course> classes = courseDao.search(c, "", "");
            long count = classes.stream().map(k -> k.courseGroup().isBlank() ? k.id() : k.courseGroup()).distinct().count();
            return Map.of("term", term, "batches", batches, "courseCount", count, "classCount", classes.size(),
                    "hasBatchSchedule", !batchDao.findAll(c).isEmpty(), "serverTime", now);
        });
    }

    // ==================== 站内通知（全角色通用） ====================

    public Map<String, Object> listNotifications(String userId) throws SQLException {
        return db.read(c -> {
            List<Notification> items = notificationDao.findByUserId(c, userId, 30);
            long unread = notificationDao.countUnread(c, userId);
            return Map.of("items", items, "unreadCount", unread);
        });
    }

    public void markNotificationRead(String userId, String id) throws SQLException {
        db.write(c -> {
            if (notificationDao.markRead(c,userId,id) == 0) throw new ApiException(404,"notification_missing","通知不存在。");
            return null;
        });
    }

    public void markAllNotificationsRead(String userId) throws SQLException {
        db.write(c -> {
            notificationDao.markAllRead(c, userId);
            return null;
        });
    }

    // ==================== 学生功能 ====================

    public Map<String, Object> studentStudyPlan(String studentId) throws SQLException {
        return db.read(c -> {
            User student = userDao.findById(c, studentId);
            List<StudyPlanItem> plan = studyPlanDao.findPlanByMajorAndGrade(c, student.major(), student.grade());
            List<CompletedCourse> completed = studyPlanDao.findCompletedByStudentId(c, studentId);
            List<Enrollment> enrolled = enrollmentDao.findByStudentId(c, studentId);

            return StudyProgress.calculate(student, plan, completed, enrolled,
                    studyPlanDao.electiveRequirements(c, student.major(), student.grade()));
        });
    }

    public Map<String, Object> catalog(String studentId, String q, String state, String category,
                                       String replacement, boolean hideCompleted) throws SQLException {
        return db.read(c -> {
            long now = System.currentTimeMillis();
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(c, studentId);
            List<WaitlistEntry> myWaitlists = waitlistDao.findByStudentId(c, studentId);
            Set<String> waitCourseIds = new HashSet<>();
            for (WaitlistEntry w : myWaitlists) waitCourseIds.add(w.courseId());

            List<StudyPlanItem> plan = studyPlanDao.findPlanByMajorAndGrade(c, student.major(), student.grade());
            Map<String, String> planTypeByGroup = new HashMap<>();
            Set<String> recommended = new HashSet<>();
            int semester = (AcademicCalendar.startYear(term) - student.grade()) * 2 + (term.name().contains("第二学期") ? 2 : 1);
            for (StudyPlanItem sp : plan) {
                planTypeByGroup.put(sp.courseGroup(), sp.courseType());
                if (sp.recommendedTerm().equals("第" + semester + "学期")) recommended.add(sp.courseGroup());
            }

            Set<String> completedGroups = new HashSet<>();
            for (CompletedCourse cc : studyPlanDao.findCompletedByStudentId(c, studentId)) {
                if (cc.score() < 60) continue;
                completedGroups.add(cc.courseGroup());
            }

            List<Enrollment> candidateSelected = new ArrayList<>(selected);
            if (!replacement.isEmpty()) candidateSelected.remove(owned(selected, replacement));

            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse(c);
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse(c);
            List<Course> courses = courseDao.search(c, q, category);

            List<Map<String, Object>> items = new ArrayList<>();
            for (Course course : courses) {
                int enrolled = enrolledCounts.getOrDefault(course.id(), 0);
                int waitCnt = waitlistCounts.getOrDefault(course.id(), 0);
                boolean already = selected.stream().anyMatch(e -> e.course().id().equals(course.id()));
                FavoriteRecord fav = favMap.get(course.id());
                boolean isWait = waitCourseIds.contains(course.id());
                boolean completed = course.courseGroup() != null && !course.courseGroup().isBlank()
                        && completedGroups.contains(course.courseGroup());
                String planType = planTypeByGroup.getOrDefault(course.courseGroup(), "");
                String reason = checkSelectable(course, candidateSelected, term, win, completedGroups, enrolled);
                if (!replacement.isEmpty() && already) reason = "已选此课程";

                if (hideCompleted && completed) continue;
                if ("selected".equals(state) && !already) continue;
                if ("available".equals(state) && !reason.isEmpty()) continue;
                if ("favorite".equals(state) && fav == null) continue;
                if ("plan".equals(state) && planType.isEmpty()) continue;
                if ("recommended".equals(state) && (!recommended.contains(course.courseGroup()) || completed)) continue;

                Map<String,Object> view = courseView(course, enrolled, waitCnt, already, fav, isWait, planType, completed, reason);
                boolean parallelQueue = myWaitlists.stream().anyMatch(entry -> course.sameSubject(entry.course()));
                view.put("canWait", !parallelQueue && enrolled >= course.capacity()
                        && checkSelectable(course,selected,term,win,completedGroups,0).isEmpty());
                items.add(view);
            }
            // 培养计划推荐（必修 -> 限选 -> 任选）优先排序
            items.sort(Comparator.comparingInt(m -> {
                String pt = (String) m.get("planType");
                if ("必修".equals(pt)) return 0;
                if ("限选".equals(pt)) return 1;
                if ("任选".equals(pt)) return 2;
                return 3;
            }));

            Map<String, Object> summary = new LinkedHashMap<>();
            int credits = totalCredits(selected);
            summary.put("count", selected.size());
            summary.put("credits", credits);
            summary.put("remainingCredits", Math.max(0, term.creditLimit() - credits));
            summary.put("favoriteCount", favMap.size());
            summary.put("waitlistCount", myWaitlists.size());
            summary.put("selectionOpen", win.open());
            summary.put("batchName", win.batchName());
            summary.put("batchStart", win.startTime());
            summary.put("batchEnd", win.endTime());
            summary.put("closedReason", win.closedReason());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("items", items);
            result.put("categories", courseDao.categoryCounts(c));
            result.put("term", term);
            result.put("summary", summary);
            result.put("revision", userDao.getRevision(c, studentId, false));
            return result;
        });
    }

    /** 满员智能替代推荐：优先推荐同课程其他教师平行班，其次推荐不与当前课表冲突的同类别有余量课程。 */
    public Map<String, Object> courseAlternatives(String studentId, String courseId) throws SQLException {
        return db.read(c -> {
            long now = System.currentTimeMillis();
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            Course target = courseDao.findById(c, courseId);
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在。");

            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            Set<String> completedGroups = new HashSet<>();
            for (CompletedCourse cc : studyPlanDao.findCompletedByStudentId(c, studentId)) if (cc.score() >= 60) completedGroups.add(cc.courseGroup());
            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse(c);
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse(c);
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(c, studentId);

            List<Map<String, Object>> sameCourseOthers = new ArrayList<>();
            if (target.courseGroup() != null && !target.courseGroup().isBlank()) {
                for (Course other : courseDao.findByGroup(c, target.courseGroup())) {
                    if (other.id().equals(courseId)) continue;
                    int enr = enrolledCounts.getOrDefault(other.id(), 0);
                    String reason = checkSelectable(other, selected, term, win, completedGroups, enr);
                    sameCourseOthers.add(courseView(other, enr, waitlistCounts.getOrDefault(other.id(), 0),
                            false, favMap.get(other.id()), false, "", false, reason));
                }
            }

            List<Map<String, Object>> similarAvailable = new ArrayList<>();
            for (Course cand : courseDao.search(c, "", target.category())) {
                if (cand.id().equals(courseId)) continue;
                if (target.courseGroup() != null && !target.courseGroup().isBlank()
                        && target.courseGroup().equals(cand.courseGroup())) continue;
                int enr = enrolledCounts.getOrDefault(cand.id(), 0);
                String reason = checkSelectable(cand, selected, term, win, completedGroups, enr);
                if (reason.isEmpty()) {
                    similarAvailable.add(courseView(cand, enr, waitlistCounts.getOrDefault(cand.id(), 0),
                            false, favMap.get(cand.id()), false, "", false, ""));
                }
            }
            return Map.of("course", target, "sameCourseOthers", sameCourseOthers, "similarAvailable", similarAvailable);
        });
    }

    public Map<String, Object> courseDetail(String courseId, User currentUser) throws SQLException {
        return db.read(c -> {
            Course course = courseDao.findById(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在，请刷新课程列表。");
            int enrolled = (int) enrollmentDao.countByCourseId(c, courseId);
            int waitCnt = waitlistDao.findByCourseId(c, courseId).size();
            List<CourseAnnouncement> announcements = teacherActionDao.findAnnouncementsByCourse(c, courseId);
            Map<String, Object> view = courseView(course, enrolled, waitCnt, false, null, false, "", false, "");
            view.put("announcements", announcements);
            return view;
        });
    }

    public Map<String, Object> listEnrollments(String studentId) throws SQLException {
        return db.read(c -> {
            long now = System.currentTimeMillis();
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(c, studentId);
            List<WaitlistEntry> waitlists = waitlistDao.findByStudentId(c, studentId);

            List<Course> draftCourses = favoriteDao.findDrafts(c, studentId);

            Map<String, Object> summary = new LinkedHashMap<>();
            int credits = totalCredits(selected);
            summary.put("count", selected.size());
            summary.put("credits", credits);
            summary.put("remainingCredits", Math.max(0, term.creditLimit() - credits));
            summary.put("favoriteCount", favMap.size());
            summary.put("waitlistCount", waitlists.size());
            summary.put("draftCount", draftCourses.size());
            summary.put("selectionOpen", win.open());
            summary.put("batchName", win.batchName());
            summary.put("batchStart", win.startTime());
            summary.put("batchEnd", win.endTime());
            summary.put("closedReason", win.closedReason());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("items", selected);
            result.put("waitlists", waitlists);
            result.put("draftCourses", draftCourses);
            result.put("summary", summary);
            result.put("term", term);
            result.put("revision", userDao.getRevision(c, studentId, false));
            return result;
        });
    }

    public Enrollment saveEnrollment(String studentId, String enrollmentId, String courseId, String ifMatch)
            throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            long now = System.currentTimeMillis();
            long revision = userDao.getRevision(c, studentId, true);
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            if (!win.open()) {
                throw new ApiException(409, "selection_closed", win.closedReason() + "，暂无法选课。");
            }
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            long createdAt = now;
            String droppedCourseId = null;
            if (enrollmentId != null) {
                Enrollment original = owned(selected, enrollmentId);
                precondition(ifMatch, revision);
                if (original.course().id().equals(courseId)) return original;
                droppedCourseId = original.course().id();
                createdAt = original.createdAt();
                selected.remove(original);
            }
            Course target = courseDao.findByIdForUpdate(c, courseId);
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在，请刷新课程列表。");
            int enrolledCount = (int) enrollmentDao.countByCourseId(c, courseId);
            Set<String> completedGroups = new HashSet<>();
            for (CompletedCourse cc : studyPlanDao.findCompletedByStudentId(c, studentId)) if (cc.score() >= 60) completedGroups.add(cc.courseGroup());

            String reason = checkSelectable(target, selected, term, win, completedGroups, enrolledCount);
            if (!reason.isEmpty()) {
                String code = enrolledCount >= target.capacity() ? "course_full" : "selection_conflict";
                throw new ApiException(409, code, reason);
            }
            String id = enrollmentId == null ? UUID.randomUUID().toString() : enrollmentId;
            if (enrollmentId == null) {
                enrollmentDao.insert(c, id, studentId, courseId, now);
            } else {
                enrollmentDao.updateCourse(c, id, studentId, courseId);
            }
            finishEnrollment(c, studentId, target);

            if (droppedCourseId != null) {
                onSeatFreed(c, droppedCourseId, term, now);
            }
            return new Enrollment(id, target, createdAt);
        });
    }

    public String deleteEnrollment(String studentId, String enrollmentId, String ifMatch) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            long now = System.currentTimeMillis();
            long revision = userDao.getRevision(c, studentId, true);
            precondition(ifMatch, revision);
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            if (!win.open()) {
                throw new ApiException(409, "selection_closed", win.closedReason() + "，暂无法退课。");
            }
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            List<String> freedCourseIds = new ArrayList<>();
            int changed;
            if (enrollmentId != null) {
                Enrollment target = owned(selected, enrollmentId);
                freedCourseIds.add(target.course().id());
                changed = enrollmentDao.deleteById(c, studentId, enrollmentId);
            } else {
                for (Enrollment e : selected) freedCourseIds.add(e.course().id());
                changed = enrollmentDao.deleteAllByStudentId(c, studentId);
            }
            if (changed > 0) userDao.incrementRevision(c, studentId);

            int promoted = 0;
            for (String cid : freedCourseIds) {
                if (onSeatFreed(c, cid, term, now)) promoted++;
            }
            return promoted > 0 ? "退课成功，已自动为 " + promoted + " 位候补同学递补名额。" : "退课成功，并已向关注余量的同学发送空位提醒。";
        });
    }

    /** 释放名额时：先尝试自动递补候补队列并发送通知；若仍有空余名额，向所有开启余量监听的同学发送捡漏提醒。 */
    private boolean onSeatFreed(Connection c, String courseId, Term term, long now) throws SQLException {
        Course course = courseDao.findByIdForUpdate(c, courseId);
        if (course == null) return false;
        boolean promoted = false;
        if (enrollmentDao.countByCourseId(c, courseId) < course.capacity()) {
            List<WaitlistEntry> queue = waitlistDao.findByCourseId(c, courseId);
            for (WaitlistEntry entry : queue) {
                User student = userDao.findById(c, entry.studentId());
                if (student == null || !student.isActive()) {
                    waitlistDao.deleteById(c, entry.id());
                    continue;
                }
                List<Enrollment> studentSelected = enrollmentDao.findByStudentId(c, entry.studentId());
                WindowCheck window = resolveWindow(c, student, term, now);
                if (!checkSelectable(course, studentSelected,term,window,passedGroups(c,student.id()),0).isEmpty()) continue;
                enrollmentDao.insert(c, UUID.randomUUID().toString(), entry.studentId(), courseId, now);
                finishEnrollment(c, entry.studentId(), course);
                notificationDao.insert(c, new Notification(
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
        if (!promoted && enrollmentDao.countByCourseId(c, courseId) < course.capacity()) {
            List<String> watchers = favoriteDao.findWatchersByCourseId(c, courseId);
            for (String watcherId : watchers) {
                notificationDao.insert(c, new Notification(
                        UUID.randomUUID().toString(), watcherId, "SEAT_OPEN",
                        "空位捡漏提醒：" + course.name(),
                        "您关注的课程“" + course.id() + " " + course.name() + "（" + course.teacher() + "）”刚释放了名额，请尽快前往选课大厅选修！",
                        courseId, false, now
                ));
            }
        }
        return promoted;
    }

    private Set<String> passedGroups(Connection c,String studentId) throws SQLException {
        Set<String> result = new HashSet<>();
        for (CompletedCourse cc : studyPlanDao.findCompletedByStudentId(c,studentId))
            if (cc.score() >= 60) result.add(cc.courseGroup());
        return result;
    }

    /** 正式选上后，本课程的预选及平行班候补都结束。保留收藏和独立的余量提醒。 */
    private void finishEnrollment(Connection c, String studentId, Course course) throws SQLException {
        for (Course draft : favoriteDao.findDrafts(c, studentId)) {
            if (course.sameSubject(draft)) favoriteDao.removeFromPlan(c, studentId, draft.id());
        }
        for (WaitlistEntry queued : waitlistDao.findByStudentId(c, studentId)) {
            if (course.sameSubject(queued.course())) waitlistDao.deleteById(c, queued.id());
        }
        userDao.incrementRevision(c, studentId);
    }

    public record FavoriteChange(boolean created, boolean inPlan, boolean watchSeat) {}

    public FavoriteChange upsertFavorite(String studentId, String courseId, Boolean plan, Boolean watch,
                                         String previousCourseId) throws SQLException {
        return db.write(c -> {
            // 与选课、调课、候补递补使用同一事务顺序，两个窗口不能同时抢占同一门课的预选位置。
            termDao.lockForChanges(c);
            Course target = courseDao.findById(c, courseId);
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在。");
            FavoriteRecord old = favoriteDao.findMapByStudentId(c, studentId).get(courseId);
            boolean inPlan = plan != null ? plan : old != null && old.inPlan();
            boolean watchSeat = watch != null ? watch : old != null && old.watchSeat();
            if (!previousCourseId.isEmpty() && !Boolean.TRUE.equals(plan))
                throw new ApiException(400, "invalid_draft", "换班时请明确选择新教学班。");

            if (inPlan) {
                // 预选只限制同课重复。不同课即使时间相同，也可放入课表比较。
                for (Enrollment enrolled : enrollmentDao.findByStudentId(c, studentId)) {
                    if (target.sameSubject(enrolled.course()))
                        throw new ApiException(409, "subject_enrolled", "已正式选中 " + enrolled.course().id() + "，请在已选课程中换班。");
                }
                Course peer = favoriteDao.findDrafts(c, studentId).stream()
                        .filter(item -> target.sameSubject(item) && !item.id().equals(courseId))
                        .findFirst().orElse(null);
                if (peer != null && previousCourseId.isEmpty())
                    throw new ApiException(409, "subject_planned", "已预选 " + peer.id() + "，同一门课只能预选一个班。请确认是否换班。");
                if (!previousCourseId.isEmpty() && (peer == null || !previousCourseId.equals(peer.id())))
                    throw new ApiException(409, "draft_changed", "原预选班已改变，请核对最新课表后再换班。");
                if (peer != null) favoriteDao.removeFromPlan(c, studentId, peer.id());
            }
            if (old == null) favoriteDao.upsert(c, studentId, courseId, inPlan, watchSeat, System.currentTimeMillis());
            else favoriteDao.updateOptions(c, studentId, courseId, inPlan, watchSeat);
            return new FavoriteChange(old == null, inPlan, watchSeat);
        });
    }

    public void removeFavorite(String studentId, String courseId) throws SQLException {
        db.write(c -> {
            termDao.lockForChanges(c);
            favoriteDao.delete(c, studentId, courseId);
            return null;
        });
    }

    public WaitlistEntry joinWaitlist(String studentId, String courseId) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            long now = System.currentTimeMillis();
            User student = userDao.findById(c, studentId);
            Term term = termDao.getCurrentTerm(c);
            WindowCheck win = resolveWindow(c, student, term, now);
            if (!win.open()) throw new ApiException(409, "selection_closed", win.closedReason() + "，无法加入候补。");
            Course course = courseDao.findByIdForUpdate(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            String reason = checkSelectable(course, selected, term, win, passedGroups(c,studentId), 0);
            if (!reason.isEmpty()) throw new ApiException(409,"selection_conflict",reason);
            int enrolled = (int) enrollmentDao.countByCourseId(c, courseId);
            if (enrolled < course.capacity()) {
                throw new ApiException(409, "seats_available", "该课程仍有剩余名额，请直接选课。");
            }
            for (WaitlistEntry queued : waitlistDao.findByStudentId(c, studentId)) {
                if (course.sameSubject(queued.course()))
                    throw new ApiException(409, "already_waitlisted", "已候补 " + queued.courseId() + "，同一门课只能候补一个班。");
            }
            String id = UUID.randomUUID().toString();
            waitlistDao.insert(c, id, studentId, courseId, now);
            int pos = waitlistDao.findByCourseId(c, courseId).size();
            return new WaitlistEntry(id, studentId, courseId, course, pos, now);
        });
    }

    public void leaveWaitlist(String studentId, String courseId) throws SQLException {
        db.write(c -> {
            termDao.lockForChanges(c);
            waitlistDao.deleteByStudentAndCourse(c, studentId, courseId);
            return null;
        });
    }

    // ==================== 教师功能 ====================

    public boolean isCourseOwnedByTeacher(String courseId, String teacherId) throws SQLException {
        return db.read(c -> {
            Course course = courseDao.findById(c, courseId);
            return course != null && teacherId.equals(course.teacherId());
        });
    }

    public boolean courseExists(String courseId) throws SQLException {
        return db.read(c -> courseDao.findById(c, courseId) != null);
    }

    public Map<String, Object> teacherCourses(String teacherId) throws SQLException {
        return db.read(c -> {
            Term term = termDao.getCurrentTerm(c);
            List<Course> courses = courseDao.findByTeacherId(c, teacherId);
            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse(c);
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse(c);
            List<CapacityRequest> myRequests = teacherActionDao.findRequestsByTeacher(c, teacherId);

            List<Map<String, Object>> items = new ArrayList<>();
            int totalEnrolled = 0, totalCapacity = 0, totalCredits = 0;
            for (Course course : courses) {
                int enrolled = enrolledCounts.getOrDefault(course.id(), 0);
                int waitCnt = waitlistCounts.getOrDefault(course.id(), 0);
                totalEnrolled += enrolled;
                totalCapacity += course.capacity();
                totalCredits += course.credits();
                Map<String, Object> view = courseView(course, enrolled, waitCnt, false, null, false, "", false, "");
                view.put("underMinimum", enrolled < course.minStudents());
                items.add(view);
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

    public Map<String, Object> teacherCourseRoster(String teacherId, String courseId) throws SQLException {
        return db.read(c -> {
            Course course = courseDao.findById(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacherId.equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "无权查看其他教师所授课程的学生名单。");
            }
            List<CourseRosterStudent> students = enrollmentDao.findRosterByCourseId(c, courseId);
            Map<String, Integer> majorBreakdown = new LinkedHashMap<>();
            Map<String, Integer> gradeBreakdown = new LinkedHashMap<>();
            for (CourseRosterStudent s : students) {
                String maj = (s.major() == null || s.major().isBlank()) ? "未标注专业" : s.major();
                majorBreakdown.merge(maj, 1, Integer::sum);
                String gr = s.grade() > 0 ? s.grade() + "级" : "未标注年级";
                gradeBreakdown.merge(gr, 1, Integer::sum);
            }
            List<CourseAnnouncement> announcements = teacherActionDao.findAnnouncementsByCourse(c, courseId);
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
                                            String textbook, String contactInfo) throws SQLException {
        return db.write(c -> {
            Course course = courseDao.findById(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacherId.equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "仅授课教师本人可修改该课程教学说明。");
            }
            courseDao.updateTeachingInfo(c, courseId, gradingPolicy, textbook, contactInfo);
            return courseDao.findById(c, courseId);
        });
    }

    public CourseAnnouncement teacherPublishAnnouncement(User teacher, String courseId, String title, String content)
            throws SQLException {
        return db.write(c -> {
            Course course = courseDao.findById(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            if (!teacher.id().equals(course.teacherId())) {
                throw new ApiException(403, "data_ownership_forbidden", "仅授课教师本人可发布该课程公告。");
            }
            long now = System.currentTimeMillis();
            CourseAnnouncement ann = new CourseAnnouncement(
                    UUID.randomUUID().toString(), courseId, teacher.id(), teacher.name(), title, content, now);
            teacherActionDao.insertAnnouncement(c, ann);
            // 向本课程全部已选学生推送站内公告通知
            for (CourseRosterStudent s : enrollmentDao.findRosterByCourseId(c, courseId)) {
                notificationDao.insert(c, new Notification(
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
                                                        String requestedLocation, String reason) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            Course course = courseDao.findById(c, courseId);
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
            teacherActionDao.insertRequest(c, req);
            boolean roomOnly = requestedCapacity == course.capacity();
            String change = roomOnly ? "更换至 " + req.requestedLocation()
                    : "容量由 " + course.capacity() + " 扩至 " + requestedCapacity + " 人";
            for (User admin : userDao.search(c, "ADMIN", "ACTIVE", "")) {
                notificationDao.insert(c, new Notification(
                        UUID.randomUUID().toString(), admin.id(), "REQUEST_RESULT",
                        (roomOnly ? "换教室申请 · " : "扩容申请 · ") + course.name(),
                        teacher.name() + "老师申请将 " + course.id() + " " + change + "。",
                        courseId, false, now
                ));
            }
            return req;
        });
    }

    // ==================== 管理员功能 ====================

    public Map<String, Object> adminStats() throws SQLException {
        return db.read(c -> {
            Term term = termDao.getCurrentTerm(c);
            long teacherCount = userDao.countByRole(c, "TEACHER");
            long studentCount = userDao.countByRole(c, "STUDENT");
            long courseCount = courseDao.countAll(c);
            long enrollmentCount = enrollmentDao.countAll(c);
            long waitlistCount = waitlistDao.countAll(c);
            long deniedLogCount = logDao.countByResult(c, "DENIED");
            long pendingReqCount = teacherActionDao.countPendingRequests(c);

            List<Course> courses = courseDao.search(c, "", "");
            Map<String, Integer> enrolledMap = enrollmentDao.countGroupedByCourse(c);
            Map<String, Integer> waitMap = waitlistDao.countGroupedByCourse(c);
            int totalCap = 0;
            List<Map<String, Object>> courseRates = new ArrayList<>();
            List<Map<String, Object>> hotCourses = new ArrayList<>();
            List<Map<String, Object>> coldCourses = new ArrayList<>();

            for (Course course : courses) {
                int enrolled = enrolledMap.getOrDefault(course.id(), 0);
                int waitCnt = waitMap.getOrDefault(course.id(), 0);
                totalCap += course.capacity();
                int rate = course.capacity() == 0 ? 0 : (int) Math.round(enrolled * 100.0 / course.capacity());
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("id", course.id());
                r.put("name", course.name());
                r.put("teacher", course.teacher());
                r.put("enrolled", enrolled);
                r.put("capacity", course.capacity());
                r.put("minStudents", course.minStudents());
                r.put("waitlistCount", waitCnt);
                r.put("rate", rate);
                courseRates.add(r);
                if (enrolled >= course.capacity() || waitCnt > 0) hotCourses.add(r);
                if (enrolled < course.minStudents()) coldCourses.add(r);
            }
            List<OperationLog> recentLogs = logDao.search(c, "", "", "", "", 8);

            Map<String, Object> overview = new LinkedHashMap<>();
            overview.put("teacherCount", teacherCount);
            overview.put("studentCount", studentCount);
            overview.put("courseCount", courseCount);
            overview.put("enrollmentCount", enrollmentCount);
            overview.put("waitlistCount", waitlistCount);
            overview.put("totalCapacity", totalCap);
            overview.put("fillRate", totalCap == 0 ? 0 : Math.round(enrollmentCount * 100.0 / totalCap));
            overview.put("deniedLogCount", deniedLogCount);
            overview.put("pendingRequests", pendingReqCount);
            overview.put("selectionOpen", term.isOpenAt(System.currentTimeMillis()));

            return Map.of(
                    "term", term,
                    "overview", overview,
                    "courseRates", courseRates,
                    "hotCourses", hotCourses,
                    "coldCourses", coldCourses,
                    "recentLogs", recentLogs
            );
        });
    }

    public Map<String,Object> adminListUsers(String role, String status, String q) throws SQLException {
        return db.read(c -> Map.of("items",userDao.search(c,role,status,q),"activeAdminCount",userDao.countActiveAdmins(c)));
    }

    public User adminCreateUser(String id, String username, String name, String role,
                                String department, int grade, String major, String password) throws SQLException {
        if (!Set.of("STUDENT", "TEACHER").contains(role)) {
            throw new ApiException(400, "invalid_role", "仅支持新增学生或教师账号。");
        }
        if (!PasswordUtil.validNewPassword(password)) {
            throw new ApiException(400, "weak_password", PasswordUtil.passwordHint());
        }
        return db.write(c -> {
            termDao.lockForChanges(c);
            if (userDao.findByLogin(c, id) != null) throw new ApiException(409, "duplicate_id", "编号 " + id + " 已被用作学工号或用户名。");
            if (!id.equals(username) && userDao.findByLogin(c, username) != null)
                throw new ApiException(409, "duplicate_username", "用户名 " + username + " 已被用作学工号或用户名。");
            User user = new User(id, username, name, role, "ACTIVE", department, grade, major, System.currentTimeMillis());
            userDao.insert(c, user, PasswordUtil.hashPassword(password));
            return user;
        });
    }

    public User adminUpdateUser(String operatorId, String id, String name, String role, String status,
                                String department, int grade, String major, String resetPassword) throws SQLException {
        if (!Set.of("ADMIN", "TEACHER", "STUDENT").contains(role)) throw new ApiException(400, "invalid_role", "无效的用户角色。");
        if (!Set.of("ACTIVE", "DISABLED").contains(status)) throw new ApiException(400, "invalid_status", "无效的账号状态。");

        return db.write(c -> {
            termDao.lockForChanges(c);
            User existing = userDao.findById(c, id);
            if (existing == null) throw new ApiException(404, "user_missing", "用户不存在。");
            validateAdminChange(c, operatorId, existing, role, status);
            userDao.update(c, id, name, role, status, department, grade, major);
            if ("TEACHER".equals(role)) courseDao.syncTeacherName(c, id, name);
            if (resetPassword != null && !resetPassword.isBlank()) {
                if (!PasswordUtil.validNewPassword(resetPassword)) throw new ApiException(400, "weak_password", PasswordUtil.passwordHint());
                userDao.updatePasswordHash(c, id, PasswordUtil.hashPassword(resetPassword));
            }
            if ("DISABLED".equals(status) || (resetPassword != null && !resetPassword.isBlank()))
                sessionDao.deleteAllByUserId(c, id);
            return userDao.findById(c, id);
        });
    }

    private void validateAdminChange(Connection c, String operatorId, User existing, String role, String status) throws SQLException {
        if ("ADMIN".equals(existing.role()) && existing.isActive()
                && (!"ADMIN".equals(role) || !"ACTIVE".equals(status)) && userDao.countActiveAdmins(c) <= 1) {
            throw new ApiException(409, "last_active_admin", "系统须保留一名启用的管理员。");
        }
        if (operatorId.equals(existing.id()) && "DISABLED".equals(status)) {
            throw new ApiException(400, "cannot_disable_self", "不能禁用当前正在使用的管理员账号。");
        }
    }

    public User adminSetUserStatus(String operatorId, String id, String status) throws SQLException {
        if (!Set.of("ACTIVE", "DISABLED").contains(status)) throw new ApiException(400, "invalid_status", "状态必须为 ACTIVE 或 DISABLED。");
        return db.write(c -> {
            termDao.lockForChanges(c);
            User existing = userDao.findById(c,id);
            if (existing == null) throw new ApiException(404,"user_missing","用户不存在。");
            validateAdminChange(c, operatorId, existing, existing.role(), status);
            userDao.updateStatus(c, id, status);
            if ("DISABLED".equals(status)) sessionDao.deleteAllByUserId(c, id);
            return userDao.findById(c, id);
        });
    }

    public Map<String, Object> adminListCourses(String q) throws SQLException {
        return db.read(c -> {
            List<Course> courses = courseDao.search(c, q, "");
            Map<String, Integer> enrolled = enrollmentDao.countGroupedByCourse(c);
            Map<String, Integer> waitlists = waitlistDao.countGroupedByCourse(c);
            List<User> teachers = userDao.findTeachers(c);
            List<Map<String, Object>> items = new ArrayList<>();
            for (Course course : courses) {
                items.add(courseView(course, enrolled.getOrDefault(course.id(), 0),
                        waitlists.getOrDefault(course.id(), 0), false, null, false, "", false, ""));
            }
            return Map.of("items", items, "teachers", teachers);
        });
    }

    /** 排课资源冲突检测：同一教师或同一教室不能在同一时间重叠排课。 */
    private void assertNoScheduleConflict(Connection c, String teacherId, String teacherName,
                                          String location, int day, int startPeriod, int endPeriod,
                                          String excludeCourseId) throws SQLException {
        List<Course> teacherClash = courseDao.findOverlappingByTeacher(c, teacherId, day, startPeriod, endPeriod, excludeCourseId);
        if (!teacherClash.isEmpty()) {
            Course clash = teacherClash.get(0);
            throw new ApiException(409, "schedule_conflict",
                    "排课冲突：授课教师 " + teacherName + " 在该时段已有课程“" + clash.id() + " " + clash.name() + "”。");
        }
        List<Course> roomClash = courseDao.findOverlappingByLocation(c, location, day, startPeriod, endPeriod, excludeCourseId);
        if (!roomClash.isEmpty()) {
            Course clash = roomClash.get(0);
            throw new ApiException(409, "schedule_conflict",
                    "排课冲突：教室“" + location + "”在该时段已被课程“" + clash.id() + " " + clash.name() + "”占用。");
        }
    }

    public Course adminCreateCourse(String id, String name, String courseGroup, String teacherId,
                                    int credits, int capacity, int minStudents, String category,
                                    int day, int startPeriod, int endPeriod, String location, String description)
            throws SQLException {
        validateCourseFields(credits, capacity, day, startPeriod, endPeriod);
        return db.write(c -> {
            termDao.lockForChanges(c);
            if (courseDao.findById(c, id) != null) throw new ApiException(409, "duplicate_course", "课程编号 " + id + " 已存在。");
            User teacher = userDao.findById(c, teacherId);
            if (teacher == null || !teacher.isTeacher()) throw new ApiException(400, "invalid_teacher", "指定的授课教师不存在。");
            assertNoScheduleConflict(c, teacher.id(), teacher.name(), location, day, startPeriod, endPeriod, "");
            Course course = new Course(id, 1, name, courseGroup, teacher.id(), teacher.name(), credits, capacity,
                    Math.max(0, minStudents), category, day, startPeriod, endPeriod, location, description,
                    "平时成绩 40% + 期末考核 60%", "", "");
            courseDao.insert(c, course);
            return course;
        });
    }

    public Course adminUpdateCourse(String id, String name, String courseGroup, String teacherId,
                                    int credits, int capacity, int minStudents, String category,
                                    int day, int startPeriod, int endPeriod, String location, String description)
            throws SQLException {
        validateCourseFields(credits, capacity, day, startPeriod, endPeriod);
        return db.write(c -> {
            termDao.lockForChanges(c);
            Course existing = courseDao.findByIdForUpdate(c, id);
            if (existing == null) throw new ApiException(404, "course_missing", "课程不存在。");
            long enrolled = enrollmentDao.countByCourseId(c, id);
            if (capacity < enrolled) throw new ApiException(409, "capacity_below_enrolled", "课程容量不能小于当前已选人数（" + enrolled + " 人）。");
            User teacher = userDao.findById(c, teacherId);
            if (teacher == null || !teacher.isTeacher()) throw new ApiException(400, "invalid_teacher", "指定的授课教师不存在。");
            assertNoScheduleConflict(c, teacher.id(), teacher.name(), location, day, startPeriod, endPeriod, id);

            Course updated = new Course(id, existing.termId(), name, courseGroup == null ? existing.courseGroup() : courseGroup, teacher.id(), teacher.name(), credits, capacity,
                    minStudents < 0 ? existing.minStudents() : minStudents, category, day, startPeriod, endPeriod, location, description,
                    existing.gradingPolicy(), existing.textbook(), existing.contactInfo());
            if (!updated.courseGroup().isBlank() && !updated.courseGroup().equals(existing.courseGroup())
                    && courseDao.wouldDuplicateSubject(c, updated))
                throw new ApiException(409, "subject_conflict", "合并后有学生会重复选中同一门课，请先核对已选和预选名单。");
            boolean scheduleChanged = day != existing.day() || startPeriod != existing.startPeriod() || endPeriod != existing.endPeriod();
            if (enrolled > 0 && scheduleChanged) {
                String other = enrollmentDao.conflictingCourse(c, updated);
                if (other != null) throw new ApiException(409, "schedule_conflict",
                        "已有学生同时选修“" + id + " " + name + "”和“" + other + "”，调课后上课时间冲突。");
            }
            if (enrolled > 0 && credits > existing.credits()) {
                int after = enrollmentDao.highestCreditTotal(c, existing.termId(), id) + credits - existing.credits();
                if (after > termDao.getCurrentTerm(c).creditLimit()) {
                    throw new ApiException(409, "credit_limit", "提高学分会使已选学生超过学期学分上限。");
                }
            }
            courseDao.update(c, updated);
            if (!updated.equals(existing)) userDao.incrementRevisionsForCourse(c, id);
            if (capacity > existing.capacity()) {
                Term term = termDao.getCurrentTerm(c);
                long now = System.currentTimeMillis();
                while (enrollmentDao.countByCourseId(c, id) < capacity && onSeatFreed(c, id, term, now)) {
                    // keep promoting
                }
            }
            return updated;
        });
    }

    public void adminDeleteCourse(String id) throws SQLException {
        db.write(c -> {
            termDao.lockForChanges(c);
            if (enrollmentDao.countByCourseId(c,id)>0)
                throw new ApiException(409,"course_in_use","课程已有选课记录，请先核对并办理学生调剂。");
            if (courseDao.deleteById(c, id) == 0) throw new ApiException(404, "course_missing", "课程不存在。");
            return null;
        });
    }

    public Map<String, Object> adminCourseRoster(String courseId) throws SQLException {
        return db.read(c -> {
            Course course = courseDao.findById(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<CourseRosterStudent> students = enrollmentDao.findRosterByCourseId(c, courseId);
            List<WaitlistEntry> waitlists = waitlistDao.findByCourseId(c, courseId);
            return Map.of("course", course, "enrolledCount", students.size(),
                    "students", students, "waitlistCount", waitlists.size());
        });
    }

    /** 管理员审批教师扩容/换教室申请（通过后自动扩容、换教室并触发候补递补）。 */
    public List<CapacityRequest> adminListCapacityRequests(String status) throws SQLException {
        return db.read(c -> teacherActionDao.findAllRequests(c, status));
    }

    public CapacityRequest adminReviewCapacityRequest(String requestId, String decision, String adminNote) throws SQLException {
        if (!Set.of("APPROVED", "REJECTED").contains(decision)) {
            throw new ApiException(400, "invalid_decision", "审批结果必须为 APPROVED 或 REJECTED。");
        }
        if ("REJECTED".equals(decision) && (adminNote == null || adminNote.isBlank()))
            throw new ApiException(400,"reason_required","请填写驳回原因。");
        return db.write(c -> {
            termDao.lockForChanges(c);
            CapacityRequest req = teacherActionDao.findRequestById(c, requestId);
            if (req == null) throw new ApiException(404, "request_missing", "扩容申请不存在。");
            if (!"PENDING".equals(req.status())) throw new ApiException(409, "already_reviewed", "该申请已审批过。");
            long now = System.currentTimeMillis();
            if ("APPROVED".equals(decision)) {
                Course course = courseDao.findByIdForUpdate(c, req.courseId());
                if (course == null) throw new ApiException(404, "course_missing", "关联课程已不存在。");
                if (req.currentCapacity() != course.capacity() || req.requestedCapacity() < enrollmentDao.countByCourseId(c,course.id()))
                    throw new ApiException(409,"capacity_changed","申请提交后课程容量已改变，请核对并重新提交申请。");
                if (req.requestedLocation() != null && !req.requestedLocation().isBlank()
                        && !req.requestedLocation().equalsIgnoreCase(course.location())) {
                    List<Course> roomClash = courseDao.findOverlappingByLocation(
                            c, req.requestedLocation(), course.day(), course.startPeriod(), course.endPeriod(), course.id());
                    if (!roomClash.isEmpty()) {
                        throw new ApiException(409, "schedule_conflict", "申请更换的教室在该时段已被“" + roomClash.get(0).name() + "”占用。");
                    }
                }
                courseDao.updateCapacityAndLocation(c, course.id(), req.requestedCapacity(), req.requestedLocation());
                userDao.incrementRevisionsForCourse(c,course.id());
                Term term = termDao.getCurrentTerm(c);
                while (req.requestedCapacity() > course.capacity()
                        && enrollmentDao.countByCourseId(c, course.id()) < req.requestedCapacity()
                        && onSeatFreed(c, course.id(), term, now)) {
                    // auto-promote waitlisted students
                }
            }
            teacherActionDao.reviewRequest(c, requestId, decision, adminNote == null ? "" : adminNote, now);
            boolean roomOnly = req.currentCapacity() == req.requestedCapacity();
            String requestType = roomOnly ? "换教室申请" : "扩容申请";
            String requestedChange = roomOnly ? req.requestedLocation() : "目标容量 " + req.requestedCapacity() + " 人";
            notificationDao.insert(c, new Notification(
                    UUID.randomUUID().toString(), req.teacherId(), "REQUEST_RESULT",
                    requestType + "已" + ("APPROVED".equals(decision) ? "通过" : "驳回"),
                    "您提交的“" + req.courseName() + "”" + requestType + "（" + requestedChange + "）已处理。"
                            + (adminNote != null && !adminNote.isBlank() ? " 备注：" + adminNote : ""),
                    req.courseId(), false, now
            ));
            return teacherActionDao.findRequestById(c, requestId);
        });
    }

    /** 管理员分年级/分批次时间窗配置。 */
    public List<SelectionBatch> adminListBatches() throws SQLException {
        return db.read(batchDao::findAll);
    }

    public SelectionBatch adminSaveBatch(String id, String name, int targetGrade, String targetMajor,
                                         long startTime, long endTime) throws SQLException {
        if (endTime <= startTime) throw new ApiException(400, "invalid_window", "批次结束时间必须晚于开始时间。");
        return db.write(c -> {
            termDao.lockForChanges(c);
            boolean isNew = (id == null || id.isBlank());
            Term term = termDao.getCurrentTerm(c);
            if (startTime < term.selectionStart() || endTime > term.selectionEnd())
                throw new ApiException(400,"batch_outside_term","批次时间须在学期的全局选课时段内。");
            if (targetGrade != 0 && !AcademicCalendar.activeGrade(targetGrade,term))
                throw new ApiException(400,"inactive_grade","请选择本学期在校的本科年级。");
            if (targetGrade != 0 && (targetMajor == null || targetMajor.isBlank())) {
                for (SelectionBatch other : batchDao.findAll(c)) {
                    if (other.id().equals(id) || other.targetGrade()==0 || !other.targetMajor().isBlank()) continue;
                    if (startTime <= other.endTime() && endTime >= other.startTime())
                        throw new ApiException(409,"batch_overlap","该时段与“" + other.name() + "”重叠，请调整错峰时间。");
                }
            }
            String bid = isNew ? "B" + UUID.randomUUID().toString().substring(0, 6).toUpperCase() : id;
            SelectionBatch batch = new SelectionBatch(bid, name, targetGrade, targetMajor == null ? "" : targetMajor, startTime, endTime);
            if (isNew) batchDao.insert(c, batch);
            else if (batchDao.update(c, batch) == 0) throw new ApiException(404, "batch_missing", "选课批次不存在。");
            return batch;
        });
    }

    public void adminDeleteBatch(String id) throws SQLException {
        db.write(c -> {
            termDao.lockForChanges(c);
            if (batchDao.deleteById(c, id) == 0) throw new ApiException(404, "batch_missing", "选课批次不存在。");
            return null;
        });
    }

    /** 管理员特殊调剂：手工为学生加课或退课（不受选课时间窗限制，仍校验容量与重复）。 */
    public Enrollment adminForceEnroll(String studentId, String courseId) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            long now = System.currentTimeMillis();
            User student = userDao.findById(c, studentId);
            if (student == null || !student.isStudent()) throw new ApiException(404, "student_missing", "学生账号不存在。");
            Course course = courseDao.findByIdForUpdate(c, courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在。");
            List<Enrollment> selected = enrollmentDao.findByStudentId(c, studentId);
            if (!student.isActive()) throw new ApiException(409,"student_disabled","该学生账号已停用。");
            String reason = checkSelectable(course,selected,termDao.getCurrentTerm(c),new WindowCheck(true,"",0,0,""),passedGroups(c,studentId),0);
            if (!reason.isEmpty()) throw new ApiException(409,"selection_conflict",reason);
            if (enrollmentDao.countByCourseId(c, courseId) >= course.capacity()) {
                throw new ApiException(409, "course_full", "课程容量已满，请先调整容量后再手工补选。");
            }
            String eid = UUID.randomUUID().toString();
            enrollmentDao.insert(c, eid, studentId, courseId, now);
            finishEnrollment(c, studentId, course);
            notificationDao.insert(c, new Notification(
                    UUID.randomUUID().toString(), studentId, "COURSE_NOTICE",
                    "教务调剂补选通知",
                    "教务管理员已为您手工补选课程“" + course.id() + " " + course.name() + "”。",
                    courseId, false, now
            ));
            return new Enrollment(eid, course, now);
        });
    }

    public void adminForceDrop(String enrollmentId) throws SQLException {
        db.write(c -> {
            termDao.lockForChanges(c);
            String cid = enrollmentDao.findCourseIdByEnrollmentId(c, enrollmentId);
            if (cid == null) throw new ApiException(404, "enrollment_missing", "选课记录不存在。");
            userDao.incrementRevisionsForCourse(c,cid);
            enrollmentDao.deleteAnyById(c, enrollmentId);
            onSeatFreed(c, cid, termDao.getCurrentTerm(c), System.currentTimeMillis());
            return null;
        });
    }

    /** 管理员批量导入账号与课程（CSV 解析后提交）。 */
    public Map<String, Object> adminImportUsers(List<Map<String, Object>> rows) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            int created = 0, skipped = 0;
            List<String> errors = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (int i = 0; i < rows.size(); i++) {
                Map<String, Object> r = rows.get(i);
                String id = String.valueOf(r.getOrDefault("id", "")).trim();
                String username = String.valueOf(r.getOrDefault("username", "")).trim();
                String name = String.valueOf(r.getOrDefault("name", "")).trim();
                String role = String.valueOf(r.getOrDefault("role", "STUDENT")).trim().toUpperCase();
                String dept = String.valueOf(r.getOrDefault("department", "")).trim();
                String major = String.valueOf(r.getOrDefault("major", "")).trim();
                int grade;
                try { grade = importNumber(r, "grade", 2024); }
                catch (IllegalArgumentException invalid) { skipped++; errors.add("第 " + (i+1) + " 行：" + invalid.getMessage()); continue; }
                if (!(r.get("password") instanceof String pw) || !PasswordUtil.validNewPassword(pw)) {
                    skipped++; errors.add("第 " + (i + 1) + " 行" + PasswordUtil.passwordHint()); continue;
                }
                if (id.isEmpty() || username.isEmpty() || name.isEmpty() || !Set.of("STUDENT", "TEACHER").contains(role)) {
                    skipped++; errors.add("第 " + (i + 1) + " 行缺少必填字段或角色无效"); continue;
                }
                if (userDao.findByLogin(c, id) != null || (!id.equals(username) && userDao.findByLogin(c, username) != null)) {
                    skipped++; errors.add("第 " + (i + 1) + " 行编号或用户名已存在（" + id + "）"); continue;
                }
                userDao.insert(c, new User(id, username, name, role, "ACTIVE", dept, grade, major, now),
                        PasswordUtil.hashPassword(pw));
                created++;
            }
            return Map.of("created", created, "skipped", skipped, "errors", errors);
        });
    }

    public Map<String, Object> adminImportCourses(List<Map<String, Object>> rows) throws SQLException {
        return db.write(c -> {
            termDao.lockForChanges(c);
            int created = 0, skipped = 0;
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                Map<String, Object> r = rows.get(i);
                try {
                    String id = String.valueOf(r.getOrDefault("id", "")).trim();
                    String name = String.valueOf(r.getOrDefault("name", "")).trim();
                    String group = String.valueOf(r.getOrDefault("courseGroup", "")).trim();
                    String teacherId = String.valueOf(r.getOrDefault("teacherId", "")).trim();
                    int credits = importNumber(r, "credits", 2);
                    int capacity = importNumber(r, "capacity", 40);
                    int minStu = importNumber(r, "minStudents", 5);
                    String category = String.valueOf(r.getOrDefault("category", "专业选修")).trim();
                    int day = importNumber(r, "day", 1);
                    int sp = importNumber(r, "startPeriod", 1);
                    int ep = importNumber(r, "endPeriod", 2);
                    String location = String.valueOf(r.getOrDefault("location", "")).trim();
                    String desc = String.valueOf(r.getOrDefault("description", "")).trim();
                    if (id.isEmpty() || name.isEmpty() || location.isEmpty() || courseDao.findById(c, id) != null) {
                        skipped++; errors.add("第 " + (i + 1) + " 行课程信息缺失或编号已存在"); continue;
                    }
                    User teacher = userDao.findById(c, teacherId);
                    if (teacher == null || !teacher.isTeacher()) {
                        skipped++; errors.add("第 " + (i + 1) + " 行教师编号无效：" + teacherId); continue;
                    }
                    validateCourseFields(credits,capacity,day,sp,ep);
                    if (minStu < 0 || minStu > capacity) throw new ApiException(400,"invalid_minimum","最低开班人数超出容量");
                    assertNoScheduleConflict(c, teacher.id(), teacher.name(), location, day, sp, ep, "");
                    courseDao.insert(c, new Course(id, 1, name, group, teacher.id(), teacher.name(), credits, capacity,
                            minStu, category, day, sp, ep, location, desc, "平时成绩 40% + 期末考核 60%", "", ""));
                    created++;
                } catch (IllegalArgumentException | ApiException ex) {
                    skipped++; errors.add("第 " + (i + 1) + " 行：" + ex.getMessage());
                }
            }
            return Map.of("created", created, "skipped", skipped, "errors", errors);
        });
    }

    private static int importNumber(Map<String,Object> row,String key,int fallback) {
        Object value = row.get(key);
        if (value == null || value.toString().isBlank()) return fallback;
        try { return new java.math.BigDecimal(value.toString().trim()).intValueExact(); }
        catch (ArithmeticException | NumberFormatException e) { throw new IllegalArgumentException(key + " 必须是整数"); }
    }

    public Term getTerm() throws SQLException {
        return db.read(termDao::getCurrentTerm);
    }

    public Term adminUpdateTerm(String name, int weeks, int creditLimit, long selectionStart, long selectionEnd)
            throws SQLException {
        if (weeks < 1 || weeks > 30) throw new ApiException(400, "invalid_weeks", "学期周数需在 1–30 之间。");
        if (creditLimit < 1 || creditLimit > 60) throw new ApiException(400, "invalid_credit_limit", "学分上限需在 1–60 之间。");
        if (selectionEnd <= selectionStart) throw new ApiException(400, "invalid_window", "选课结束时间必须晚于开始时间。");
        return db.write(c -> {
            termDao.lockForChanges(c);
            if (creditLimit < enrollmentDao.highestCreditTotal(c, 1, null))
                throw new ApiException(409,"credit_limit","学分上限低于学生已选学分，请先核对课表。");
            Term term = new Term(1, name, weeks, creditLimit, selectionStart, selectionEnd);
            termDao.updateTerm(c, term);
            return term;
        });
    }

    public List<OperationLog> adminSearchLogs(String operator, String action, String method, String result, int limit)
            throws SQLException {
        return db.read(c -> logDao.search(c, operator, action, method, result, limit));
    }

    private static void validateCourseFields(int credits, int capacity, int day, int startPeriod, int endPeriod) {
        if (credits < 1 || credits > 12) throw new ApiException(400, "invalid_credits", "学分需在 1–12 之间。");
        if (capacity < 1 || capacity > 500) throw new ApiException(400, "invalid_capacity", "课程容量需在 1–500 之间。");
        if (day < 1 || day > 7) throw new ApiException(400, "invalid_day", "上课星期需在 1–7 之间。");
        if (startPeriod < 1 || endPeriod > 12 || endPeriod < startPeriod) {
            throw new ApiException(400, "invalid_period", "上课节次范围不正确（1–12 节，且结束节次不小于开始节次）。");
        }
    }
}
