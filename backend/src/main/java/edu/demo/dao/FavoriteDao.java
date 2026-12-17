package edu.demo.dao;

import edu.demo.model.Models.FavoriteRecord;
import edu.demo.model.Models.Course;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** 课程收藏、预选课表与退课余量监听数据访问接口。 */
public interface FavoriteDao {
    Map<String, FavoriteRecord> findMapByStudentId(Connection c, String studentId) throws SQLException;

    List<Course> findDrafts(Connection c, String studentId) throws SQLException;

    int removeFromPlan(Connection c, String studentId, String courseId) throws SQLException;

    List<String> findWatchersByCourseId(Connection c, String courseId) throws SQLException;

    void upsert(Connection c, String studentId, String courseId, boolean inPlan, boolean watchSeat, long createdAt) throws SQLException;

    int updateOptions(Connection c, String studentId, String courseId, boolean inPlan, boolean watchSeat) throws SQLException;

    int delete(Connection c, String studentId, String courseId) throws SQLException;
}
