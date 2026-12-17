package edu.demo.util;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.*;
import static edu.demo.util.Database.exec;

/** 四年制本科按九月换学年。演示排期只在首次建库或升级原始默认排期时写入。 */
public final class AcademicCalendar {
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");
    private AcademicCalendar() {}

    public static int startYear(edu.demo.model.Models.Term term) {
        var years = java.util.regex.Pattern.compile("(?:19|20)[0-9]{2}").matcher(term.name());
        if (years.find()) return Integer.parseInt(years.group());
        return cycleYear(term.selectionStart());
    }

    private static int cycleYear(long now) {
        LocalDate date = Instant.ofEpochMilli(now).atZone(CAMPUS).toLocalDate();
        return date.getYear() - (date.getMonthValue() < 9 ? 1 : 0);
    }
    public static boolean activeGrade(int grade, edu.demo.model.Models.Term term) {
        int newest = startYear(term);
        return grade >= newest - 3 && grade <= newest;
    }

    private static long time(int day, int hour) {
        return LocalDateTime.of(2026,12,day,hour,0).atZone(CAMPUS).toInstant().toEpochMilli();
    }

    static void install(Connection c, boolean fresh) throws SQLException {
        String[] ids = {"B002","B003","B004","B001"};
        String[] oldNames = {"2023级 高年级正选批次","2024级 常规正选批次","2025级 新生选课批次（暂未开放演示）","2022级 毕业班优先选课"};
        String[] names = {"毕业年级补退选","三年级补退选","二年级补退选","一年级补退选"};
        int[] starts = {8,11,13,15};
        int[] ends = {10,12,14,16};
        for (int i=0; i<ids.length; i++) {
            int grade = 2023+i;
            if (fresh) {
                exec(c,"INSERT INTO selection_batches(id,name,target_grade,target_major,start_time,end_time) VALUES(?,?,?,'',?,?)",
                        ids[i],names[i],grade,time(starts[i],9),time(ends[i],17));
            } else {
                exec(c,"UPDATE selection_batches SET name=?,target_grade=?,start_time=?,end_time=? WHERE id=? AND name=? AND target_grade=? AND target_major='' AND start_time=? AND end_time=1830297599000",
                        names[i],grade,time(starts[i],9),time(ends[i],17),ids[i],oldNames[i],i==3 ? 2022 : grade,
                        i==2 ? 1819670400000L : 1767225600000L);
            }
        }
        // Preserve a wider global window when a registrar has configured additional or custom batches.
        if (fresh || Database.scalar(c,"SELECT COUNT(*) FROM selection_batches WHERE start_time < ? OR end_time > ?",time(8,9),time(16,17)) == 0)
            exec(c,"UPDATE terms SET selection_start=?,selection_end=? WHERE id=1 AND selection_start=1767225600000 AND selection_end=1830297599000",time(8,9),time(16,17));
    }
}

