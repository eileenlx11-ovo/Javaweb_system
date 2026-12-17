package edu.demo.dao;

import edu.demo.model.Models.CompletedCourse;
import edu.demo.model.Models.StudyPlanItem;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 培养计划与学生已修课程数据访问接口。 */
public interface StudyPlanDao {
    List<StudyPlanItem> findPlanByMajorAndGrade(Connection c, String major, int grade) throws SQLException;

    java.util.Map<String,Integer> electiveRequirements(Connection c, String major, int grade) throws SQLException;

    List<CompletedCourse> findCompletedByStudentId(Connection c, String studentId) throws SQLException;
}
