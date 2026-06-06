package com.tour.backend.controller;

import com.tour.backend.model.AmapConfig;
import com.tour.backend.model.AmapPlace;
import com.tour.backend.model.AmapRoutePlan;
import com.tour.backend.model.FoodRatingRequest;
import com.tour.backend.model.FoodRatingSummary;
import com.tour.backend.service.AmapService;
import com.tour.backend.service.FoodRatingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/amap")
public class AmapController {

    private final AmapService amapService;
    private final FoodRatingService foodRatingService;

    public AmapController(AmapService amapService, FoodRatingService foodRatingService) {
        this.amapService = amapService;
        this.foodRatingService = foodRatingService;
    }

    @GetMapping("/config")
    public AmapConfig config() {
        return amapService.config();
    }

    @GetMapping("/places")
    public List<AmapPlace> places(@RequestParam(defaultValue = "热门景点") String keywords,
                                  @RequestParam(defaultValue = "北京") String city,
                                  @RequestParam(required = false) String types,
                                  @RequestParam(defaultValue = "12") int limit) {
        return amapService.search(keywords, city, types, limit);
    }

    @GetMapping("/scenic")
    public List<AmapPlace> scenic(@RequestParam(defaultValue = "热门景点") String keywords,
                                  @RequestParam(defaultValue = "北京") String city,
                                  @RequestParam(defaultValue = "12") int limit) {
        return amapService.scenicPlaces(keywords, city, limit);
    }

    @GetMapping("/foods")
    public List<AmapPlace> foods(@RequestParam(defaultValue = "美食") String keywords,
                                 @RequestParam(defaultValue = "北京") String city,
                                 @RequestParam(required = false) String location,
                                 @RequestParam(defaultValue = "12") int limit) {
        return amapService.foodPlaces(keywords, city, location, limit);
    }

    @GetMapping("/around")
    public List<AmapPlace> around(@RequestParam(defaultValue = "") String keywords,
                                  @RequestParam String location,
                                  @RequestParam(required = false) String types,
                                  @RequestParam(defaultValue = "12") int limit) {
        return amapService.around(keywords, location, types, limit);
    }

    @GetMapping("/route/walking")
    public AmapRoutePlan walking(@RequestParam String origin,
                                 @RequestParam String destination) {
        return amapService.walkingRoute(origin, destination);
    }

    @PostMapping("/foods/rating")
    public FoodRatingSummary rateFood(@Valid @RequestBody FoodRatingRequest request) {
        return foodRatingService.rate(request);
    }
}
