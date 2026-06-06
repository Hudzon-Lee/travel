package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record RoutePlanRequest(
        @NotBlank String startId,
        @NotBlank String endId,
        String strategy,
        String mode,
        String algorithm,
        List<String> viaIds,
        Boolean returnToStart
) {
}
