package com.tour.backend.model;

public record GraphNode(
        String id,
        String name,
        String type,
        Coordinate coordinate,
        String floor
) {
}
