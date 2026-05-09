package com.tour.backend.model;

import java.util.List;

public record User(
        String id,
        String username,
        String password,
        String displayName,
        String email,
        String role,
        List<String> interests,
        String bio
) {
}
