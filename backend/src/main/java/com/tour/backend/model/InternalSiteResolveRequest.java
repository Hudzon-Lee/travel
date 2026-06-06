package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

public record InternalSiteResolveRequest(
        @NotBlank String name,
        String city,
        double lat,
        double lon,
        String source
) {
}
