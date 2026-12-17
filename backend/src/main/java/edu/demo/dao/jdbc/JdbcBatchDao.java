package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.BatchDao;
import edu.demo.model.Models.SelectionBatch;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** BatchDao 的 JDBC 实现类。 */
public final class JdbcBatchDao implements BatchDao {

    private static SelectionBatch map(ResultSet r) throws SQLException {
        return new SelectionBatch(
                r.getString("id"),
                r.getString("name"),
                r.getInt("target_grade"),
                r.getString("target_major"),
                r.getLong("start_time"),
                r.getLong("end_time")
        );
    }

    @Override
    public List<SelectionBatch> findAll(Connection c) throws SQLException {
        return rows(c, "SELECT * FROM selection_batches ORDER BY start_time ASC, id ASC", JdbcBatchDao::map);
    }

    @Override
    public SelectionBatch findById(Connection c, String id) throws SQLException {
        return one(c, "SELECT * FROM selection_batches WHERE id = ?", JdbcBatchDao::map, id);
    }

    @Override
    public void insert(Connection c, SelectionBatch b) throws SQLException {
        exec(c, "INSERT INTO selection_batches(id, name, target_grade, target_major, start_time, end_time) VALUES(?,?,?,?,?,?)",
                b.id(), b.name(), b.targetGrade(), b.targetMajor(), b.startTime(), b.endTime());
    }

    @Override
    public int update(Connection c, SelectionBatch b) throws SQLException {
        return exec(c, "UPDATE selection_batches SET name = ?, target_grade = ?, target_major = ?, start_time = ?, end_time = ? WHERE id = ?",
                b.name(), b.targetGrade(), b.targetMajor(), b.startTime(), b.endTime(), b.id());
    }

    @Override
    public int deleteById(Connection c, String id) throws SQLException {
        return exec(c, "DELETE FROM selection_batches WHERE id = ?", id);
    }
}
