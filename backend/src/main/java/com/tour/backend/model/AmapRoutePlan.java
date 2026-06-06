package com.tour.backend.model;

import java.util.List;

public record AmapRoutePlan(
        String mode,
        double distance,
        double duration,
        List<GeoPoint> path,
        List<String> instructions
) {
}
