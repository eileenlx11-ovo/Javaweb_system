package edu.demo.dao;

import edu.demo.model.OperationLog;
import java.util.List;

/** 操作日志数据访问接口。 */
public interface OperationLogDao {
    void insert(OperationLog log);

    List<OperationLog> search(String operator, String action, String method, String result, int limit);

    long countByResult(String result);
}
