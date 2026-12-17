package edu.demo.model;

public record SelectionBatch(
        String id,
        String name,
        int targetGrade,
        String targetMajor,
        long startTime,
        long endTime
) {
    public boolean isOpenAt(long now) {
        return now >= startTime && now <= endTime;
    }
}
