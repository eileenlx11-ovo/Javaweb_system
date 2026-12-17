package edu.demo.service;

import edu.demo.model.*;
import java.util.*;

final class StudyProgress {
    private StudyProgress() {}
    static StudyReport calculate(User student, List<StudyPlanItem> plan, List<CompletedCourse> history,
                                        List<Enrollment> enrolled, Map<String,Integer> electiveMinimums) {
        Map<String,CompletedCourse> grades = new HashMap<>();
        for (var result : history) grades.put(result.courseGroup(), result);
        Set<String> current = new HashSet<>();
        for (var record : enrolled) current.add(record.course().courseGroup());
        Map<String,List<StudyPlanItem>> grouped = new LinkedHashMap<>();
        for (String name : List.of("通识教育","学科基础","专业教育","实践教学")) grouped.put(name,new ArrayList<>());
        for (var course : plan) grouped.computeIfAbsent(course.module(), k -> new ArrayList<>()).add(course);
        List<StudyReport.Module> modules = new ArrayList<>();
        List<StudyReport.Item> items = new ArrayList<>();
        int total = 0, earned = 0, requiredGap = 0, studying = 0;
        for (var entry : grouped.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            int compulsory = 0, passedRequired = 0, passedElective = 0, enrolledCredits = 0, electivePool = 0;
            for (var course : entry.getValue()) {
                var record = grades.get(course.courseGroup());
                boolean passed = record != null && record.score() >= 60;
                boolean required = "必修".equals(course.courseType());
                String status = passed ? "COMPLETED" : current.contains(course.courseGroup()) ? "ENROLLED" : record != null ? "FAILED" : "PENDING";
                if (required) {
                    compulsory += course.credits();
                    if (passed) passedRequired += course.credits();
                } else {
                    electivePool += course.credits();
                    if (passed) passedElective += course.credits();
                }
                if ("ENROLLED".equals(status)) enrolledCredits += course.credits();
                items.add(new StudyReport.Item(course.id(),entry.getKey(),course.courseGroup(),
                        course.courseName(),course.courseType(),course.credits(),course.recommendedTerm(),status));
            }
            int elective = electiveMinimums.getOrDefault(entry.getKey(),electivePool);
            int recognized = passedRequired + Math.min(elective,passedElective);
            int required = compulsory + elective;
            total += required;
            earned += recognized;
            requiredGap += compulsory - passedRequired;
            studying += enrolledCredits;
            modules.add(new StudyReport.Module(entry.getKey(), required, recognized, enrolledCredits,
                    required - recognized, compulsory, elective));
        }
        return new StudyReport(student.major(), student.grade(), List.copyOf(items), List.copyOf(modules),
                List.copyOf(history), earned, total, requiredGap, studying);
    }
}
