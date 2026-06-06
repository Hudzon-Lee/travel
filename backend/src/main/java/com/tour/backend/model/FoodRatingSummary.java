package com.tour.backend.model;

public record FoodRatingSummary(
        String placeId,
        String placeName,
        double userRating,
        int userRatingCount
) {
}
