package com.tour.backend.model;

import java.util.List;

public record SearchResponse<T>(
        String query,
        int total,
        List<T> items
) {
}
