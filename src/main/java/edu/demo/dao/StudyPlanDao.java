package edu.demo.dao;

import edu.demo.model.CompletedCourse;
import edu.demo.model.StudyPlanItem;
import java.util.List;

/** 培养计划与学生已修课程数据访问接口。 */
public interface StudyPlanDao {
    List<StudyPlanItem> findPlanByMajorAndGrade(String major, int grade);

    java.util.Map<String,Integer> electiveRequirements(String major, int grade);

    List<CompletedCourse> findCompletedByStudentId(String studentId);
}
