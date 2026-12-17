package edu.demo.model;

import java.util.List;

public record EnrollmentList(List<Enrollment> items, List<WaitlistEntry> waitlists, List<Course> draftCourses,
                             SelectionSummary summary, Term term, long revision) {
    public EnrollmentList {
        items = List.copyOf(items);
        waitlists = List.copyOf(waitlists);
        draftCourses = List.copyOf(draftCourses);
    }
}
