package edu.demo.model;

public record SelectionSummary(int count, int credits, int remainingCredits, int favoriteCount,
                               int waitlistCount, Integer draftCount, boolean selectionOpen, String batchName,
                               long batchStart, long batchEnd, String closedReason) {}
