package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

public record IndoorRouteRequest(
        @NotBlank String startNodeId,
        @NotBlank String targetNodeId,
        String strategy
) {
}
