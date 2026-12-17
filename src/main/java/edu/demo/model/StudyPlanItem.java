package edu.demo.model;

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
