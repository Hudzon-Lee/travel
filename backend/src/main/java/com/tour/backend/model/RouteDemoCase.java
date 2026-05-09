package com.tour.backend.model;

import java.util.List;

public record RouteDemoCase(
        String id,
        String title,
        String description,
        String startId,
        String endId,
        List<String> viaIds,
        String strategy,
        String algorithm,
        RoutePlanResponse preview
) {
}
