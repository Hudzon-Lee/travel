package com.tour.backend.model;

public record GeoPoint(
        double lat,
        double lon,
        String label
) {
}
