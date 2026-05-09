package com.tour.backend.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record UserRegisterRequest(
        @NotBlank String username,
        @NotBlank String password,
        @NotBlank String displayName,
        @Email String email,
        List<String> interests,
        String bio
) {
}
