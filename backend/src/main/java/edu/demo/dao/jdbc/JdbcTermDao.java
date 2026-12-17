package edu.demo.dao.jdbc;

import static edu.demo.util.Database.*;

import edu.demo.dao.TermDao;
import edu.demo.model.Models.Term;
import java.sql.Connection;
import java.sql.SQLException;

/** TermDao 的 JDBC 实现类。 */
public final class JdbcTermDao implements TermDao {

    @Override
    public Term getCurrentTerm(Connection c) throws SQLException {
        return one(c,
                "SELECT id, name, weeks, credit_limit, selection_start, selection_end FROM terms WHERE id = 1",
                r -> new Term(
                        r.getInt("id"),
                        r.getString("name"),
                        r.getInt("weeks"),
                        r.getInt("credit_limit"),
                        r.getLong("selection_start"),
                        r.getLong("selection_end")
                ));
    }

    @Override
    public void lockForChanges(Connection c) throws SQLException {
        // 同一学期的选退课、调课及规则变更按顺序校验并提交。
        scalar(c, "SELECT id FROM terms WHERE id=1 FOR UPDATE");
    }

    @Override
    public void updateTerm(Connection c, Term term) throws SQLException {
        exec(c,
                "UPDATE terms SET name = ?, weeks = ?, credit_limit = ?, selection_start = ?, selection_end = ? WHERE id = 1",
                term.name(), term.weeks(), term.creditLimit(), term.selectionStart(), term.selectionEnd());
    }
}
