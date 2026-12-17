package edu.demo.model;

public record Term(
        int id,
        String name,
        int weeks,
        int creditLimit,
        long selectionStart,
        long selectionEnd
) {
    public static final int CURRENT_TERM_ID = 1;

    public boolean isOpenAt(long now) {
        return now >= selectionStart && now <= selectionEnd;
    }
}
