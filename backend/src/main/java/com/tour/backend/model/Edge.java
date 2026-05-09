package com.tour.backend.model;

public record Edge(
        String from,
        String to,
        double distance,
        double congestion,
        double idealSpeed,
        String roadType,
        boolean bidirectional
) {
}
