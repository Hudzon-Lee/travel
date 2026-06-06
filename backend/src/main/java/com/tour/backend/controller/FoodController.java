package com.tour.backend.controller;

import com.tour.backend.model.FoodStore;
import com.tour.backend.model.SearchResponse;
import com.tour.backend.service.FoodService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/foods")
public class FoodController {

    private final FoodService foodService;

    public FoodController(FoodService foodService) {
        this.foodService = foodService;
    }

    @GetMapping("/recommend")
    public List<FoodStore> recommend(@RequestParam(required = false) String cuisine,
                                     @RequestParam(defaultValue = "rating") String orderBy,
                                     @RequestParam(required = false) String startNodeId) {
        return foodService.recommendTop10(cuisine, orderBy, startNodeId);
    }

    @GetMapping("/search")
    public SearchResponse<FoodStore> search(@RequestParam(required = false) String query,
                                            @RequestParam(required = false) String cuisine,
                                            @RequestParam(defaultValue = "rating") String orderBy,
                                            @RequestParam(required = false) String startNodeId) {
        return foodService.search(query, cuisine, orderBy, startNodeId);
    }
}
