package com.tour.backend.controller;

import com.tour.backend.model.InternalRouteRequest;
import com.tour.backend.model.IndoorRouteRequest;
import com.tour.backend.model.InternalSiteResolveRequest;
import com.tour.backend.model.RoutePlanResponse;
import com.tour.backend.service.InternalNavigationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/internal")
public class InternalNavigationController {

    private final InternalNavigationService internalNavigationService;

    public InternalNavigationController(InternalNavigationService internalNavigationService) {
        this.internalNavigationService = internalNavigationService;
    }

    @PostMapping("/sites/resolve")
    public Map<String, Object> resolve(@Valid @RequestBody InternalSiteResolveRequest request) {
        return internalNavigationService.resolve(request);
    }

    @GetMapping("/sites/{siteId}/map")
    public Map<String, Object> map(@PathVariable String siteId) {
        return internalNavigationService.map(siteId);
    }

    @PostMapping("/sites/{siteId}/route")
    public RoutePlanResponse route(@PathVariable String siteId, @Valid @RequestBody InternalRouteRequest request) {
        return internalNavigationService.route(siteId, request);
    }

    @GetMapping("/sites/{siteId}/nearby")
    public List<Map<String, Object>> nearby(@PathVariable String siteId,
                                            @RequestParam String startNodeId,
                                            @RequestParam(required = false) String category,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "10") int limit) {
        return internalNavigationService.nearby(siteId, startNodeId, category, keyword, limit);
    }

    @GetMapping("/indoor/buildings")
    public List<Map<String, Object>> indoorBuildings() {
        return internalNavigationService.indoorBuildings();
    }

    @GetMapping("/indoor/buildings/{buildingId}/map")
    public Map<String, Object> indoorMap(@PathVariable String buildingId) {
        return internalNavigationService.indoorMap(buildingId);
    }

    @PostMapping("/indoor/buildings/{buildingId}/route")
    public Map<String, Object> indoorRoute(@PathVariable String buildingId, @Valid @RequestBody IndoorRouteRequest request) {
        return internalNavigationService.indoorRoute(buildingId, request);
    }
}
