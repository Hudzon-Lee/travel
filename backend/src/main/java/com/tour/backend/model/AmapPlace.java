package com.tour.backend.model;

import java.util.List;

public record AmapPlace(
        String id,
        String name,
        String address,
        String type,
        String typeCode,
        String cityName,
        String district,
        double lon,
        double lat,
        String tel,
        String businessArea,
        Double rating,
        Double cost,
        String openTime,
        List<String> photos,
        Double userRating,
        Integer userRatingCount
) {
}
