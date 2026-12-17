package edu.demo.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import edu.demo.model.Term;
import java.time.Instant;

class AcademicCalendarTest {
    @Test void nameWinsAndOnlyFourGradesAreActive() {
        Term term = new Term(1, "2026–2027 学年", 16, 18, 0, 1);
        assertEquals(2026, AcademicCalendar.startYear(term));
        for (int grade = 2022; grade <= 2027; grade++) {
            assertEquals(grade >= 2023 && grade <= 2026, AcademicCalendar.activeGrade(grade, term));
        }
    }

    @Test void septemberBoundaryUsesCampusTime() {
        long september = Instant.parse("2026-08-31T16:00:00Z").toEpochMilli();
        assertEquals(2025, AcademicCalendar.startYear(new Term(1,"秋季",16,18,september-1,september)));
        assertEquals(2026, AcademicCalendar.startYear(new Term(1,"秋季",16,18,september,september+1)));
    }
}
