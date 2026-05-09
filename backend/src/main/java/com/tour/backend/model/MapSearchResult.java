package com.tour.backend.model;

public record MapSearchResult(
        long placeId,
        String displayName,
        double lat,
        double lon,
        String category,
        String type
) {
}
