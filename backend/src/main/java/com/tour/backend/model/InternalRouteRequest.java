package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record InternalRouteRequest(
        @NotBlank String startNodeId,
        List<String> targetNodeIds,
        boolean returnToStart,
        String strategy,
        String mode,
        String algorithm
) {
}
