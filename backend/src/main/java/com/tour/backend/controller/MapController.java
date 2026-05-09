package com.tour.backend.controller;

import com.tour.backend.model.MapProviderConfig;
import com.tour.backend.model.MapSearchResult;
import com.tour.backend.service.MapService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/map")
public class MapController {

    private final MapService mapService;

    public MapController(MapService mapService) {
        this.mapService = mapService;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return mapService.summary();
    }

    @GetMapping("/provider")
    public MapProviderConfig provider() {
        return mapService.providerConfig();
    }

    @GetMapping
    public Map<String, Object> mapData() {
        return mapService.mapData();
    }

    @GetMapping("/search")
    public List<MapSearchResult> search(@RequestParam String query) {
        return mapService.searchPlace(query);
    }
}
