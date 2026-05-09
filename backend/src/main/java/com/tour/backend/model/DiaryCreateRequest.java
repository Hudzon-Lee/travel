package com.tour.backend.model;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record DiaryCreateRequest(
        @NotBlank String title,
        @NotBlank String destination,
        @NotBlank String author,
        @NotBlank String content,
        List<String> media,
        List<String> interests
) {
}
