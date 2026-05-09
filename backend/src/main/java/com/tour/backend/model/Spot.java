package com.tour.backend.model;

import java.util.List;

public record Spot(
        String id,
        String name,
        String category,
        String zone,
        List<String> tags,
        double popularity,
        double rating,
        double interestScore,
        Coordinate coordinate
) {
}
