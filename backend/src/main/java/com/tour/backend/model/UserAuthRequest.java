package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

public record UserAuthRequest(
        @NotBlank String username,
        @NotBlank String password
) {
}
