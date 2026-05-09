package com.tour.backend.controller;

import com.tour.backend.model.SearchResponse;
import com.tour.backend.model.Spot;
import com.tour.backend.service.SpotService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/spots")
public class SpotController {

    private final SpotService spotService;

    public SpotController(SpotService spotService) {
        this.spotService = spotService;
    }

    @GetMapping("/recommend")
    public List<Spot> recommend(@RequestParam(required = false) String interest,
                                @RequestParam(defaultValue = "popularity") String orderBy) {
        return spotService.recommendTop10(interest, orderBy);
    }

    @GetMapping("/search")
    public SearchResponse<Spot> search(@RequestParam(required = false) String query,
                                       @RequestParam(required = false) String category,
                                       @RequestParam(defaultValue = "popularity") String orderBy) {
        return spotService.search(query, category, orderBy);
    }

    @GetMapping
    public List<Spot> all() {
        return spotService.allSpots();
    }
}
