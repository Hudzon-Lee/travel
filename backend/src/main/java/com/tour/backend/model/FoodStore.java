package com.tour.backend.model;

import java.util.List;

public record FoodStore(
        String id,
        String name,
        String restaurant,
        String cuisine,
        List<String> tags,
        double popularity,
        double rating,
        String nearNodeId,
        Coordinate coordinate
) {
}
