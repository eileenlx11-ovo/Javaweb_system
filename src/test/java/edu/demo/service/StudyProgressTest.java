package edu.demo.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import edu.demo.model.*;
import java.util.*;

class StudyProgressTest {
    private StudyPlanItem subject(String id, String kind, int credits) {
        return new StudyPlanItem(id, "软件工程", 2024, id, id, kind, credits, "第1学期", "专业教育");
    }

    @Test void excessElectivesNeverFillCompulsoryGapAndRetakeCountsAsEnrolled() {
        User student = new User("S","s","学生","STUDENT","ACTIVE","",2024,"软件工程",0);
        var plan = List.of(subject("A","必修",3),subject("B","限选",4),subject("C","必修",2),subject("D","任选",1));
        var history = List.of(new CompletedCourse("S","A","A",3,59,""),
                new CompletedCourse("S","B","B",4,60,""),new CompletedCourse("S","C","C",2,55,""));
        var course = new Course("1",1,"C","C","T","",2,10,1,"",1,1,2,"","","","","");
        var report = StudyProgress.calculate(student, plan, history, List.of(new Enrollment("e",course,0)),
                Map.of("专业教育",2));
        assertEquals(7, report.planTotalCredits());
        assertEquals(2, report.completedCredits());
        assertEquals(5, report.requiredGapCredits());
        assertEquals(2, report.enrolledCredits());
        assertEquals(5, report.modules().get(0).gap());
        assertEquals(List.of("FAILED","COMPLETED","ENROLLED","PENDING"),
                report.planItems().stream().map(i -> i.status()).toList());
        assertEquals(10, StudyProgress.calculate(student,plan,history,List.of(),Map.of()).planTotalCredits());
    }
}
