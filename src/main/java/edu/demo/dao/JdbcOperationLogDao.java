package edu.demo.dao;

import edu.demo.model.OperationLog;
import java.util.ArrayList;
import java.util.List;

/** OperationLogDao 的 JDBC 实现类。 */
public final class JdbcOperationLogDao extends JdbcDao implements OperationLogDao {
    public JdbcOperationLogDao(TransactionManager tx) { super(tx); }

    @Override
    public void insert(OperationLog log) {
        exec(
                "INSERT INTO operation_logs(created_at, operator_id, operator_name, operator_role, action, "
                        + "http_method, request_uri, client_ip, status_code, result, duration_ms, detail) "
                        + "VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                log.createdAt(), log.operatorId(), log.operatorName(), log.operatorRole(), log.action(),
                log.httpMethod(), log.requestUri(), log.clientIp(), log.statusCode(),
                log.result(), log.durationMs(), log.detail());
    }

    @Override
    public List<OperationLog> search(String operator, String action,
                                     String method, String result, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, created_at, operator_id, operator_name, operator_role, action, "
                        + "http_method, request_uri, client_ip, status_code, result, duration_ms, detail "
                        + "FROM operation_logs WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (operator != null && !operator.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(CONCAT(operator_id, ' ', operator_name, ' ', operator_role))) > 0");
            params.add(operator.trim());
        }
        if (action != null && !action.isBlank()) {
            sql.append(" AND LOCATE(LOWER(?), LOWER(CONCAT(action, ' ', request_uri, ' ', detail))) > 0");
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
        return rows(sql.toString(), r -> new OperationLog(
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
    public long countByResult(String result) {
        return scalar("SELECT COUNT(*) FROM operation_logs WHERE result = ?", result);
    }
}
