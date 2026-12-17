package edu.demo.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

abstract class JdbcDao {
    private final TransactionManager tx;

    JdbcDao(TransactionManager tx) { this.tx = tx; }

    @FunctionalInterface
    interface Row<T> { T read(ResultSet result) throws SQLException; }

    private static void bind(PreparedStatement statement, Object[] values) throws SQLException {
        for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
    }

    // READ_COMMITTED 下空结果没有行可锁。只为尚未建档的标识或待安排的时段互斥。
    // 每笔事务独占一条物理连接，提交或回滚后关闭连接即释放 MySQL 命名锁。
    final void reserve(String resource) {
        if (scalar("SELECT GET_LOCK(SHA2(CONCAT(DATABASE(), ':', ?), 256), 10)", resource) != 1)
            throw new DataAccessException("等待并发维护操作超时");
    }

    final int exec(String sql, Object... args) {
        try (var statement = tx.currentConnection().prepareStatement(sql)) {
            bind(statement, args);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("数据库写入失败", e);
        }
    }

    final <T> List<T> rows(String sql, Row<T> mapper, Object... args) {
        try (var statement = tx.currentConnection().prepareStatement(sql)) {
            bind(statement, args);
            try (var rs = statement.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rs.next()) result.add(mapper.read(rs));
                return result;
            }
        } catch (SQLException e) {
            throw new DataAccessException("数据库查询失败", e);
        }
    }

    final <T> T one(String sql, Row<T> mapper, Object... args) {
        List<T> result = rows(sql, mapper, args);
        return result.isEmpty() ? null : result.get(0);
    }

    final long scalar(String sql, Object... args) {
        Long result = one(sql, r -> r.getLong(1), args);
        return result == null ? 0 : result;
    }
}
