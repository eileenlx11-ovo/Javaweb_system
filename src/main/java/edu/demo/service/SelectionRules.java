package edu.demo.service;

import edu.demo.dao.*;
import edu.demo.model.*;
import java.util.*;

public final class SelectionRules {
    private final BatchDao batchDao;
    private final StudyPlanDao studyPlanDao;

    public SelectionRules(BatchDao batchDao, StudyPlanDao studyPlanDao) {
        this.batchDao = batchDao;
        this.studyPlanDao = studyPlanDao;
    }

    static Enrollment owned(List<Enrollment> selected, String id) {
        return selected.stream()
                .filter(e -> e.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ApiException(404, "enrollment_missing", "选课记录不存在，请刷新我的课程。"));
    }

    static int totalCredits(List<Enrollment> selected) {
        return selected.stream().mapToInt(e -> e.course().credits()).sum();
    }

    record WindowCheck(boolean open, String batchName, long startTime, long endTime, String closedReason) { }

    WindowCheck resolveWindow(User student, Term term, long now) {
        List<SelectionBatch> all = batchDao.findAll();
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

    static SelectionDecision checkSelectable(Course candidate, List<Enrollment> selected, Term term,
                                          WindowCheck win, Set<String> completedGroups,
                                          int enrolledCount) {
        if (!win.open()) return new SelectionDecision(SelectionDecision.Code.WINDOW_CLOSED, win.closedReason());
        if (candidate.courseGroup() != null && !candidate.courseGroup().isBlank()
                && completedGroups.contains(candidate.courseGroup())) {
            return new SelectionDecision(SelectionDecision.Code.ALREADY_COMPLETED, "该课程已在历史学期修读通过");
        }
        for (Enrollment enrollment : selected) {
            if (enrollment.course().id().equals(candidate.id())) return SelectionDecision.SELECTED;
            if (candidate.sameSubject(enrollment.course())) {
                return new SelectionDecision(SelectionDecision.Code.SAME_SUBJECT, "已选修同课程（" + enrollment.course().id() + " " + enrollment.course().teacher() + "班）");
            }
            if (candidate.overlaps(enrollment.course())) return new SelectionDecision(SelectionDecision.Code.TIME_CONFLICT, "与“" + enrollment.course().name() + "”上课时间冲突");
        }
        if (totalCredits(selected) + candidate.credits() > term.creditLimit()) {
            return new SelectionDecision(SelectionDecision.Code.CREDIT_LIMIT, "超过本学期 " + term.creditLimit() + " 学分上限");
        }
        if (enrolledCount >= candidate.capacity()) {
            return new SelectionDecision(SelectionDecision.Code.COURSE_FULL, "课程名额已满（可查看同课其他教师或加入候补）");
        }
        return SelectionDecision.AVAILABLE;
    }
    Set<String> passedGroups(String studentId) {
        Set<String> result = new HashSet<>();
        for (CompletedCourse cc : studyPlanDao.findCompletedByStudentId(studentId))
            if (cc.score() >= 60) result.add(cc.courseGroup());
        return result;
    }

    static SelectionSummary summary(List<Enrollment> selected, Term term, WindowCheck win,
                                    int favoriteCount, int waiting, Integer drafts) {
        int credits = totalCredits(selected);
        return new SelectionSummary(selected.size(), credits, Math.max(0, term.creditLimit() - credits),
                favoriteCount, waiting, drafts, win.open(), win.batchName(), win.startTime(), win.endTime(),
                win.closedReason());
    }
}
