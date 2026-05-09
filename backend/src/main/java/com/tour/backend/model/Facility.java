package com.tour.backend.model;

public record Facility(
        String id,
        String name,
        String category,
        String nearNodeId,
        Coordinate coordinate
) {
}
