package edu.demo.dao;

import edu.demo.model.SelectionBatch;
import java.util.List;

/** 分年级/分批次选课时间窗数据访问接口。 */
public interface BatchDao {
    void reserveGradeWindow();

    List<SelectionBatch> findAll();

    void insert(SelectionBatch batch);

    int update(SelectionBatch batch);

    int deleteById(String id);
}
