package com.tour.backend.model;

import java.util.List;
import java.util.Map;

public record SystemOverview(
        Map<String, Object> metrics,
        List<Spot> recommendedSpots,
        List<FoodStore> recommendedFoods,
        List<Diary> recommendedDiaries,
        List<UserSummary> activeUsers
) {
}
