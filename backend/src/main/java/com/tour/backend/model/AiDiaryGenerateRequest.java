package com.tour.backend.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record AiDiaryGenerateRequest(
        @NotBlank String topic,
        @NotBlank String targetAudience,
        @NotBlank String tone,
        @NotBlank String publishScenario,
        @Min(0) @Max(8) int imageCount
) {
}
