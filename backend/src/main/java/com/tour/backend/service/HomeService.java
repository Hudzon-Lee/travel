package com.tour.backend.service;

import com.tour.backend.model.SystemOverview;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class HomeService {

    private final MapService mapService;
    private final SpotService spotService;
    private final FoodService foodService;
    private final DiaryService diaryService;
    private final UserService userService;

    public HomeService(MapService mapService, SpotService spotService, FoodService foodService, DiaryService diaryService, UserService userService) {
        this.mapService = mapService;
        this.spotService = spotService;
        this.foodService = foodService;
        this.diaryService = diaryService;
        this.userService = userService;
    }

    public SystemOverview overview() {
        Map<String, Object> metrics = new LinkedHashMap<>(mapService.summary());
        metrics.put("userCount", userService.list().size());
        metrics.put("diaryCount", diaryService.list(null, "popularity").total());
        metrics.put("theme", "个性化推荐 + 校园/景区一体化导航");

        return new SystemOverview(
                metrics,
                spotService.recommendTop10("摄影", "popularity").stream().limit(6).toList(),
                foodService.recommendTop10(null, "rating", null),
                diaryService.recommend("建筑", "interest", 6),
                userService.list().stream().limit(6).toList()
        );
    }
}
