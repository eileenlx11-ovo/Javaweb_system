package edu.demo.dao;

import edu.demo.model.Models.SelectionBatch;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 分年级/分批次选课时间窗数据访问接口。 */
public interface BatchDao {
    List<SelectionBatch> findAll(Connection c) throws SQLException;

    SelectionBatch findById(Connection c, String id) throws SQLException;

    void insert(Connection c, SelectionBatch batch) throws SQLException;

    int update(Connection c, SelectionBatch batch) throws SQLException;

    int deleteById(Connection c, String id) throws SQLException;
}
