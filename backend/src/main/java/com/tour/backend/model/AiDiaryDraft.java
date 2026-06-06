package com.tour.backend.model;

import java.util.List;

public record AiDiaryDraft(
        String title,
        String summary,
        List<String> tags,
        String coverImagePrompt,
        String coverImageUrl,
        List<AiDiaryParagraph> paragraphs,
        String content
) {
}
