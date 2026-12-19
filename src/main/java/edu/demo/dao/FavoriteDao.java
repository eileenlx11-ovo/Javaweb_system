package edu.demo.dao;

import edu.demo.model.FavoriteRecord;
import edu.demo.model.Course;
import java.util.List;
import java.util.Map;

/** 课程收藏、预选课表与退课余量监听数据访问接口。 */
public interface FavoriteDao {
    Map<String, FavoriteRecord> findMapByStudentId(String studentId);

    List<String> findDraftStudentIds(String courseId);

    List<Course> findDrafts(String studentId);

    int removeDraft(String studentId, String courseId);

    List<String> findWatchersByCourseId(String courseId);

    void upsert(String studentId, String courseId, boolean inDraft, boolean watchSeat, long createdAt);

    int delete(String studentId, String courseId);
}
