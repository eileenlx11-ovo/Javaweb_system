package edu.demo.dao;

import edu.demo.model.Models.Term;
import java.sql.Connection;
import java.sql.SQLException;

/** 学期与选课时间窗口数据访问接口。 */
public interface TermDao {
    Term getCurrentTerm(Connection c) throws SQLException;

    void lockForChanges(Connection c) throws SQLException;

    void updateTerm(Connection c, Term term) throws SQLException;
}
