package com.tour.backend.model;

public record RouteSegment(
        String from,
        String to,
        double distance,
        double estimatedMinutes,
        String roadType
) {
}
