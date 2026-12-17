package edu.demo.service;

import java.time.*;
import edu.demo.model.Term;

/** 四年制本科按九月换学年。 */
public final class AcademicCalendar {
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");
    private AcademicCalendar() {}

    public static int startYear(Term term) {
        var years = java.util.regex.Pattern.compile("(?:19|20)[0-9]{2}").matcher(term.name());
        if (years.find()) return Integer.parseInt(years.group());
        return cycleYear(term.selectionStart());
    }

    private static int cycleYear(long now) {
        LocalDate date = Instant.ofEpochMilli(now).atZone(CAMPUS).toLocalDate();
        return date.getYear() - (date.getMonthValue() < 9 ? 1 : 0);
    }
    public static boolean activeGrade(int grade, Term term) {
        int newest = startYear(term);
        return grade >= newest - 3 && grade <= newest;
    }
}
