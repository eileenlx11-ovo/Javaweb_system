package edu.demo.dao;

import edu.demo.model.Term;

/** TermDao 的 JDBC 实现类。 */
public final class JdbcTermDao extends JdbcDao implements TermDao {
    public JdbcTermDao(TransactionManager tx) { super(tx); }

    @Override
    public Term getCurrentTerm() {
        Term term = one(
                "SELECT id, name, weeks, credit_limit, selection_start, selection_end FROM terms WHERE id = ?",
                r -> new Term(
                        r.getInt("id"),
                        r.getString("name"),
                        r.getInt("weeks"),
                        r.getInt("credit_limit"),
                        r.getLong("selection_start"),
                        r.getLong("selection_end")
                ), Term.CURRENT_TERM_ID);
        if (term == null) throw new DataAccessException("请先初始化当前学期");
        return term;
    }

    @Override
    public void shareRules() {
        // 并行选课共享学期规则，仅与修改学期上限的 UPDATE 互斥。
        scalar("SELECT id FROM terms WHERE id=? FOR SHARE", Term.CURRENT_TERM_ID);
    }

    @Override
    public void updateTerm(Term term) {
        exec(
                "UPDATE terms SET name = ?, weeks = ?, credit_limit = ?, selection_start = ?, selection_end = ? WHERE id = ?",
                term.name(), term.weeks(), term.creditLimit(), term.selectionStart(), term.selectionEnd(), Term.CURRENT_TERM_ID);
    }
}
