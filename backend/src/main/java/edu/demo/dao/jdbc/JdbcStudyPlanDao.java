package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.StudyPlanDao;
import edu.demo.model.Models.CompletedCourse;
import edu.demo.model.Models.StudyPlanItem;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** StudyPlanDao 的 JDBC 实现类。 */
public final class JdbcStudyPlanDao implements StudyPlanDao {

    @Override
    public List<StudyPlanItem> findPlanByMajorAndGrade(Connection c, String major, int grade) throws SQLException {
        return rows(c, "SELECT * FROM study_plans WHERE major=? AND grade=? ORDER BY recommended_term, course_group",
                r -> new StudyPlanItem(r.getString("id"), major, grade, r.getString("course_group"),
                        r.getString("course_name"), r.getString("course_type"), r.getInt("credits"),
                        r.getString("recommended_term"), r.getString("module")), major, grade);
    }

    @Override
    public java.util.Map<String,Integer> electiveRequirements(Connection c, String major, int grade) throws SQLException {
        java.util.Map<String,Integer> result = new java.util.LinkedHashMap<>();
        for (var row : rows(c, "SELECT module,elective_min FROM study_module_rules WHERE major=? AND grade=?",
                r -> java.util.Map.entry(r.getString(1), r.getInt(2)), major, grade)) result.put(row.getKey(),row.getValue());
        return result;
    }

    @Override
    public List<CompletedCourse> findCompletedByStudentId(Connection c, String studentId) throws SQLException {
        return rows(c,
                "SELECT * FROM completed_courses WHERE student_id = ? ORDER BY term_name, course_group",
                r -> new CompletedCourse(
                        r.getString("student_id"), r.getString("course_group"), r.getString("course_name"),
                        r.getInt("credits"), r.getInt("score"), r.getString("term_name")
                ),
                studentId);
    }
}
