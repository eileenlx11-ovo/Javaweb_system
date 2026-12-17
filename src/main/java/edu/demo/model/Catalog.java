package edu.demo.model;

import java.util.List;

public record Catalog(List<CourseView> items, List<CategoryCount> categories, Term term,
                      SelectionSummary summary, long revision) {
    public Catalog {
        items = List.copyOf(items);
        categories = List.copyOf(categories);
    }
}
