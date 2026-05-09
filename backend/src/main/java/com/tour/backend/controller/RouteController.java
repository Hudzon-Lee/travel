package com.tour.backend.controller;

import com.tour.backend.model.RouteDemoCase;
import com.tour.backend.model.RoutePlanRequest;
import com.tour.backend.model.RoutePlanResponse;
import com.tour.backend.service.RouteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/route")
public class RouteController {

    private final RouteService routeService;

    public RouteController(RouteService routeService) {
        this.routeService = routeService;
    }

    @PostMapping("/plan")
    public RoutePlanResponse plan(@Valid @RequestBody RoutePlanRequest request) {
        return routeService.plan(request);
    }

    @GetMapping("/samples")
    public List<RouteDemoCase> samples() {
        return routeService.demoCases();
    }

    @GetMapping("/indoor")
    public Map<String, Object> indoor(@RequestParam(defaultValue = "N0_0") String gateId,
                                      @RequestParam(defaultValue = "N9_12") String roomId) {
        return routeService.indoorNavigation(gateId, roomId);
    }

    @GetMapping("/nearby")
    public List<Map<String, Object>> nearby(@RequestParam(defaultValue = "N0_0") String startNodeId,
                                            @RequestParam(required = false) String category,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "10") int limit,
                                            @RequestParam(required = false) Double lat,
                                            @RequestParam(required = false) Double lon) {
        if (lat != null && lon != null) {
            return routeService.nearbyFacilitiesFromLocation(lat, lon, category, keyword, limit);
        }
        return routeService.nearbyFacilities(startNodeId, category, keyword, limit);
    }

    @GetMapping("/current-location")
    public Map<String, Object> currentLocation(@RequestParam double lat,
                                               @RequestParam double lon,
                                               @RequestParam(required = false) String category,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(defaultValue = "10") int limit) {
        return routeService.currentLocationContext(lat, lon, category, keyword, limit);
    }
}
