package edu.demo.dao;

import edu.demo.model.CompletedCourse;
import edu.demo.model.StudyPlanItem;
import java.util.List;

/** StudyPlanDao 的 JDBC 实现类。 */
public final class JdbcStudyPlanDao extends JdbcDao implements StudyPlanDao {
    public JdbcStudyPlanDao(TransactionManager tx) { super(tx); }

    @Override
    public List<StudyPlanItem> findPlanByMajorAndGrade(String major, int grade) {
        return rows("SELECT * FROM study_plans WHERE major=? AND grade=? ORDER BY recommended_term, course_group",
                r -> new StudyPlanItem(r.getString("id"), major, grade, r.getString("course_group"),
                        r.getString("course_name"), r.getString("course_type"), r.getInt("credits"),
                        r.getString("recommended_term"), r.getString("module")), major, grade);
    }

    @Override
    public java.util.Map<String,Integer> electiveRequirements(String major, int grade) {
        java.util.Map<String,Integer> result = new java.util.LinkedHashMap<>();
        for (var row : rows("SELECT module,elective_min FROM study_module_rules WHERE major=? AND grade=?",
                r -> java.util.Map.entry(r.getString(1), r.getInt(2)), major, grade)) result.put(row.getKey(),row.getValue());
        return result;
    }

    @Override
    public List<CompletedCourse> findCompletedByStudentId(String studentId) {
        return rows(
                "SELECT * FROM completed_courses WHERE student_id = ? ORDER BY term_name, course_group",
                r -> new CompletedCourse(
                        r.getString("student_id"), r.getString("course_group"), r.getString("course_name"),
                        r.getInt("credits"), r.getInt("score"), r.getString("term_name")
                ),
                studentId);
    }
}
