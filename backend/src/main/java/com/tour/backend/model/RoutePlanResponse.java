package com.tour.backend.model;

import java.util.List;

public record RoutePlanResponse(
        String strategy,
        String algorithm,
        double totalDistance,
        double totalMinutes,
        List<GraphNode> path,
        List<RouteSegment> segments,
        List<String> visitOrder,
        List<String> instructions,
        List<GeoPoint> geoPath,
        double walkingDistance,
        double bikeDistance,
        double shuttleDistance
) {
}
