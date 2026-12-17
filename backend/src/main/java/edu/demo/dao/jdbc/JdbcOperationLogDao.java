package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.OperationLogDao;
import edu.demo.model.Models.OperationLog;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** OperationLogDao 的 JDBC 实现类。 */
public final class JdbcOperationLogDao implements OperationLogDao {

    @Override
    public void insert(Connection c, OperationLog log) throws SQLException {
        exec(c,
                "INSERT INTO operation_logs(created_at, operator_id, operator_name, operator_role, action, "
                        + "http_method, request_uri, client_ip, status_code, result, duration_ms, detail) "
                        + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                log.createdAt(), log.operatorId(), log.operatorName(), log.operatorRole(), log.action(),
                log.httpMethod(), log.requestUri(), log.clientIp(), log.statusCode(),
                log.result(), log.durationMs(), log.detail());
    }

    @Override
    public List<OperationLog> search(Connection c, String operator, String action,
                                     String method, String result, int limit) throws SQLException {
        StringBuilder sql = new StringBuilder(
                "SELECT id, created_at, operator_id, operator_name, operator_role, action, "
                        + "http_method, request_uri, client_ip, status_code, result, duration_ms, detail "
                        + "FROM operation_logs WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (operator != null && !operator.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(operator_id || ' ' || operator_name || ' ' || operator_role)) > 0");
            params.add(operator.trim());
        }
        if (action != null && !action.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(action || ' ' || request_uri || ' ' || detail)) > 0");
            params.add(action.trim());
        }
        if (method != null && !method.isBlank() && !"ALL".equalsIgnoreCase(method)) {
            sql.append(" AND http_method = ?");
            params.add(method.toUpperCase());
        }
        if (result != null && !result.isBlank() && !"ALL".equalsIgnoreCase(result)) {
            sql.append(" AND result = ?");
            params.add(result.toUpperCase());
        }
        int safeLimit = Math.max(1, Math.min(limit, 200));
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT ?");
        params.add(safeLimit);
        return rows(c, sql.toString(), r -> new OperationLog(
                r.getLong("id"),
                r.getLong("created_at"),
                r.getString("operator_id"),
                r.getString("operator_name"),
                r.getString("operator_role"),
                r.getString("action"),
                r.getString("http_method"),
                r.getString("request_uri"),
                r.getString("client_ip"),
                r.getInt("status_code"),
                r.getString("result"),
                r.getLong("duration_ms"),
                r.getString("detail")
        ), params.toArray());
    }

    @Override
    public long countAll(Connection c) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM operation_logs");
    }

    @Override
    public long countByResult(Connection c, String result) throws SQLException {
        return scalar(c, "SELECT COUNT(*) FROM operation_logs WHERE result = ?", result);
    }
}
