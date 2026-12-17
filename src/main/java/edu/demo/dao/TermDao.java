package edu.demo.dao;

import edu.demo.model.Term;

/** 学期与选课时间窗口数据访问接口。 */
public interface TermDao {
    Term getCurrentTerm();

    void shareRules();

    void updateTerm(Term term);
}
