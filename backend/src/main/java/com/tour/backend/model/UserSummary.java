package com.tour.backend.model;

import java.util.List;

public record UserSummary(
        String id,
        String username,
        String displayName,
        String email,
        String role,
        List<String> interests,
        String bio
) {
}
