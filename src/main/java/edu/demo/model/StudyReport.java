package edu.demo.model;

import java.util.List;

public record StudyReport(String major, int grade, List<Item> planItems, List<Module> modules,
                          List<CompletedCourse> completedCourses, int completedCredits, int planTotalCredits,
                          int requiredGapCredits, int enrolledCredits) {
    public record Item(String id, String module, String courseGroup, String courseName, String courseType,
                       int credits, String recommendedTerm, String status) {}
    public record Module(String name, int required, int earned, int enrolled, int gap, int compulsory, int electiveMin) {}
}
