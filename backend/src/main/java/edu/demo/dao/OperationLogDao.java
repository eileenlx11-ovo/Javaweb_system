package edu.demo.dao;

import edu.demo.model.Models.OperationLog;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 操作日志数据访问接口。 */
public interface OperationLogDao {
    void insert(Connection c, OperationLog log) throws SQLException;

    List<OperationLog> search(Connection c, String operator, String action, String method, String result, int limit) throws SQLException;

    long countAll(Connection c) throws SQLException;

    long countByResult(Connection c, String result) throws SQLException;
}
