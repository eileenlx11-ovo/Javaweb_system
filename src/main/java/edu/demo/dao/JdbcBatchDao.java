package edu.demo.dao;

import edu.demo.model.SelectionBatch;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** BatchDao 的 JDBC 实现类。 */
public final class JdbcBatchDao extends JdbcDao implements BatchDao {
    public JdbcBatchDao(TransactionManager tx) { super(tx); }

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
    public void reserveGradeWindow() {
        reserve("grade-window");
    }

    @Override
    public List<SelectionBatch> findAll() {
        return rows("SELECT * FROM selection_batches ORDER BY start_time ASC, id ASC", JdbcBatchDao::map);
    }

    @Override
    public void insert(SelectionBatch b) {
        exec("INSERT INTO selection_batches(id, name, target_grade, target_major, start_time, end_time) VALUES(?,?,?,?,?,?)",
                b.id(), b.name(), b.targetGrade(), b.targetMajor(), b.startTime(), b.endTime());
    }

    @Override
    public int update(SelectionBatch b) {
        return exec("UPDATE selection_batches SET name = ?, target_grade = ?, target_major = ?, start_time = ?, end_time = ? WHERE id = ?",
                b.name(), b.targetGrade(), b.targetMajor(), b.startTime(), b.endTime(), b.id());
    }

    @Override
    public int deleteById(String id) {
        return exec("DELETE FROM selection_batches WHERE id = ?", id);
    }
}
