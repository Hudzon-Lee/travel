package com.tour.backend.model;

public record AiDiaryParagraph(
        String heading,
        String text,
        String imagePrompt,
        String imageUrl
) {
}
