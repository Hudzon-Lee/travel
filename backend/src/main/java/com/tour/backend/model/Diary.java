package com.tour.backend.model;

import java.util.List;

public record Diary(
        String id,
        String title,
        String destination,
        String author,
        String content,
        List<String> media,
        double popularity,
        double rating,
        List<String> interests,
        int ratingCount,
        int originalBytes,
        int compressedBytes
) {
    public Diary(
            String id,
            String title,
            String destination,
            String author,
            String content,
            List<String> media,
            double popularity,
            double rating,
            List<String> interests
    ) {
        this(id, title, destination, author, content, media, popularity, rating, interests, 1, 0, 0);
    }
}
