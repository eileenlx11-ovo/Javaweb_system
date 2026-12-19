package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;
import static edu.demo.service.SelectionRules.*;

public final class CatalogService {
    private final Transactions db;
    private final UserDao userDao;
    private final TermDao termDao;
    private final BatchDao batchDao;
    private final CourseDao courseDao;
    private final StudyPlanDao studyPlanDao;
    private final EnrollmentDao enrollmentDao;
    private final FavoriteDao favoriteDao;
    private final WaitlistDao waitlistDao;
    private final TeacherActionDao teacherActionDao;

    private final SelectionRules rules;

    public CatalogService(Transactions db, UserDao userDao, TermDao termDao,
                          BatchDao batchDao, CourseDao courseDao, StudyPlanDao studyPlanDao,
                          EnrollmentDao enrollmentDao, FavoriteDao favoriteDao, WaitlistDao waitlistDao,
                          TeacherActionDao teacherActionDao, SelectionRules rules) {
        this.db = db;
        this.rules = rules;
        this.userDao = userDao;
        this.termDao = termDao;
        this.batchDao = batchDao;
        this.courseDao = courseDao;
        this.studyPlanDao = studyPlanDao;
        this.enrollmentDao = enrollmentDao;
        this.favoriteDao = favoriteDao;
        this.waitlistDao = waitlistDao;
        this.teacherActionDao = teacherActionDao;
    }

    public Map<String, Object> publicPortal() {
        return db.read(() -> {
            Term term = termDao.getCurrentTerm();
            long now = System.currentTimeMillis();
            List<SelectionBatch> all = batchDao.findAll();
            List<SelectionBatch> batches = all.stream()
                    .filter(b -> b.targetGrade() == 0 || AcademicCalendar.activeGrade(b.targetGrade(), term))
                    .filter(b -> b.endTime() >= term.selectionStart() && b.startTime() <= term.selectionEnd())
                    .map(b -> new SelectionBatch(b.id(), b.name(), b.targetGrade(), b.targetMajor(),
                            Math.max(b.startTime(),term.selectionStart()), Math.min(b.endTime(),term.selectionEnd()))).toList();
            List<Course> classes = courseDao.search("", "");
            long count = classes.stream().map(k -> k.courseGroup().isBlank() ? k.id() : k.courseGroup()).distinct().count();
            return Map.of("term", term, "batches", batches, "courseCount", count, "classCount", classes.size(),
                    "hasBatchSchedule", !all.isEmpty(), "serverTime", now);
        });
    }

    public StudyReport studentStudyPlan(String studentId) {
        return db.read(() -> {
            User student = userDao.findById(studentId);
            List<StudyPlanItem> plan = studyPlanDao.findPlanByMajorAndGrade(student.major(), student.grade());
            List<CompletedCourse> completed = studyPlanDao.findCompletedByStudentId(studentId);
            List<Enrollment> enrolled = enrollmentDao.findByStudentId(studentId);

            return StudyProgress.calculate(student, plan, completed, enrolled,
                    studyPlanDao.electiveRequirements(student.major(), student.grade()));
        });
    }

    public Catalog catalog(String studentId, String q, String scope, String state, String category,
                                       String replacement, boolean hideCompleted) {
        return db.read(() -> {
            long now = System.currentTimeMillis();
            User student = userDao.findById(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(studentId);
            List<WaitlistEntry> myWaitlists = waitlistDao.findByStudentId(studentId);
            Set<String> waitCourseIds = new HashSet<>();
            for (WaitlistEntry w : myWaitlists) waitCourseIds.add(w.courseId());

            List<StudyPlanItem> plan = studyPlanDao.findPlanByMajorAndGrade(student.major(), student.grade());
            Map<String, String> planTypeByGroup = new HashMap<>();
            Set<String> recommended = new HashSet<>();
            int semester = (AcademicCalendar.startYear(term) - student.grade()) * 2 + (term.name().contains("第二学期") ? 2 : 1);
            for (StudyPlanItem sp : plan) {
                planTypeByGroup.put(sp.courseGroup(), sp.courseType());
                if (sp.recommendedTerm().equals("第" + semester + "学期")) recommended.add(sp.courseGroup());
            }

            Set<String> completedGroups = rules.passedGroups(studentId);

            List<Enrollment> candidateSelected = new ArrayList<>(selected);
            if (!replacement.isEmpty()) candidateSelected.remove(owned(selected, replacement));

            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse();
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse();
            List<Course> courses = courseDao.search(q, category);

            List<CourseView> items = new ArrayList<>();
            for (Course course : courses) {
                int enrolled = enrolledCounts.getOrDefault(course.id(), 0);
                int waitCnt = waitlistCounts.getOrDefault(course.id(), 0);
                boolean already = selected.stream().anyMatch(e -> e.course().id().equals(course.id()));
                FavoriteRecord fav = favMap.get(course.id());
                boolean isWait = waitCourseIds.contains(course.id());
                boolean completed = course.courseGroup() != null && !course.courseGroup().isBlank()
                        && completedGroups.contains(course.courseGroup());
                String planType = planTypeByGroup.getOrDefault(course.courseGroup(), "");
                var decision = checkSelectable(course, candidateSelected, term, win, completedGroups, enrolled);
                if (!replacement.isEmpty() && already) decision = SelectionDecision.SELECTED;

                if (hideCompleted && completed) continue;
                if ("selected".equals(state) && !already) continue;
                if ("available".equals(state) && !decision.allowed()) continue;
                if ("favorite".equals(state) && fav == null) continue;
                if ("draft".equals(state) && (fav == null || !fav.inDraft())) continue;
                if ("plan".equals(scope) && planType.isEmpty()) continue;
                if ("recommended".equals(scope) && (!recommended.contains(course.courseGroup()) || completed)) continue;

                boolean parallelQueue = myWaitlists.stream().anyMatch(entry -> course.sameSubject(entry.course()));
                boolean canWait = !parallelQueue && enrolled >= course.capacity()
                        && checkSelectable(course,selected,term,win,completedGroups,0).allowed();
                var stateView = new CourseView.StudentState(already, fav, isWait, planType, completed, decision, canWait);
                items.add(CourseView.of(course, enrolled, waitCnt, stateView, null, null));
            }
            // 培养计划推荐（必修 -> 限选 -> 任选）优先排序
            items.sort(Comparator.comparingInt(m -> {
                String pt = m.planType();
                if ("必修".equals(pt)) return 0;
                if ("限选".equals(pt)) return 1;
                if ("任选".equals(pt)) return 2;
                return 3;
            }));

            return new Catalog(items, courseDao.categoryCounts(), term,
                    summary(selected, term, win, favMap.size(), myWaitlists.size(), null),
                    userDao.getRevision(studentId, false));
        });
    }

    /** 满员智能替代推荐：优先推荐同课程其他教师平行班，其次推荐不与当前课表冲突的同类别有余量课程。 */
    public Map<String, Object> courseAlternatives(String studentId, String courseId) {
        return db.read(() -> {
            long now = System.currentTimeMillis();
            User student = userDao.findById(studentId);
            Term term = termDao.getCurrentTerm();
            WindowCheck win = rules.resolveWindow(student, term, now);
            Course target = courseDao.findById(courseId);
            if (target == null) throw new ApiException(404, "course_missing", "课程不存在。");

            List<Enrollment> selected = enrollmentDao.findByStudentId(studentId);
            Set<String> completedGroups = rules.passedGroups(studentId);
            Map<String, Integer> enrolledCounts = enrollmentDao.countGroupedByCourse();
            Map<String, Integer> waitlistCounts = waitlistDao.countGroupedByCourse();
            Map<String, FavoriteRecord> favMap = favoriteDao.findMapByStudentId(studentId);

            List<CourseView> sameCourseOthers = new ArrayList<>();
            if (target.courseGroup() != null && !target.courseGroup().isBlank()) {
                for (Course other : courseDao.findByGroup(target.courseGroup())) {
                    if (other.id().equals(courseId)) continue;
                    int enr = enrolledCounts.getOrDefault(other.id(), 0);
                    var decision = checkSelectable(other, selected, term, win, completedGroups, enr);
                    sameCourseOthers.add(CourseView.of(other, enr, waitlistCounts.getOrDefault(other.id(), 0),
                            new CourseView.StudentState(false, favMap.get(other.id()), false, "", false, decision, null), null, null));
                }
            }

            List<CourseView> similarAvailable = new ArrayList<>();
            for (Course cand : courseDao.search("", target.category())) {
                if (cand.id().equals(courseId)) continue;
                if (target.courseGroup() != null && !target.courseGroup().isBlank()
                        && target.courseGroup().equals(cand.courseGroup())) continue;
                int enr = enrolledCounts.getOrDefault(cand.id(), 0);
                var decision = checkSelectable(cand, selected, term, win, completedGroups, enr);
                if (decision.allowed()) {
                    similarAvailable.add(CourseView.of(cand, enr, waitlistCounts.getOrDefault(cand.id(), 0),
                            new CourseView.StudentState(false, favMap.get(cand.id()), false, "", false, decision, null), null, null));
                }
            }
            return Map.of("course", target, "sameCourseOthers", sameCourseOthers, "similarAvailable", similarAvailable);
        });
    }

    public CourseView courseDetail(String courseId) {
        return db.read(() -> {
            Course course = courseDao.findById(courseId);
            if (course == null) throw new ApiException(404, "course_missing", "课程不存在，请刷新课程列表。");
            int enrolled = (int) enrollmentDao.countByCourseId(courseId);
            int waitCnt = waitlistDao.findByCourseId(courseId).size();
            List<CourseAnnouncement> announcements = teacherActionDao.findAnnouncementsByCourse(courseId);
            return CourseView.of(course, enrolled, waitCnt, null, null, announcements);
        });
    }
}
