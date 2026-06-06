package com.tour.backend.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record FoodRatingRequest(
        @NotBlank String placeId,
        @NotBlank String placeName,
        @Min(1) @Max(5) int score
) {
}
