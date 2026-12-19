package edu.demo.model;

/** 选课判断及显示给学生的具体说明。 */
public record SelectionDecision(Code code, String message) {
    public enum Code {
        AVAILABLE, WINDOW_CLOSED, ALREADY_COMPLETED, ALREADY_SELECTED, SAME_SUBJECT,
        TIME_CONFLICT, CREDIT_LIMIT, COURSE_FULL
    }

    public static final SelectionDecision AVAILABLE = new SelectionDecision(Code.AVAILABLE, "");
    public static final SelectionDecision SELECTED = new SelectionDecision(Code.ALREADY_SELECTED, "已选此课程");

    public boolean allowed() {
        return code == Code.AVAILABLE;
    }
}
