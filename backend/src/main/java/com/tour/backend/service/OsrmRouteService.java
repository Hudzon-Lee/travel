package com.tour.backend.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tour.backend.model.GeoPoint;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class OsrmRouteService {

    private final RestClient restClient;

    @Value("${app.map.osrm-route-url:https://router.project-osrm.org/route/v1/foot}")
    private String osrmRouteUrl;

    public OsrmRouteService(@Value("${app.map.user-agent}") String userAgent) {
        this.restClient = RestClient.builder()
                .defaultHeader("User-Agent", userAgent)
                .build();
    }

    public Optional<List<GeoPoint>> routeGeometry(List<GeoPoint> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return Optional.empty();
        }
        try {
            String coordinates = waypoints.stream()
                    .map(point -> String.format(Locale.US, "%.7f,%.7f", point.lon(), point.lat()))
                    .collect(Collectors.joining(";"));
            String url = osrmRouteUrl + "/" + coordinates + "?overview=full&geometries=geojson&steps=false";
            OsrmResponse response = restClient.get()
                    .uri(url)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(OsrmResponse.class);
            if (response == null || response.routes() == null || response.routes().isEmpty()) {
                return Optional.empty();
            }
            OsrmGeometry geometry = response.routes().get(0).geometry();
            if (geometry == null || geometry.coordinates() == null || geometry.coordinates().isEmpty()) {
                return Optional.empty();
            }
            List<GeoPoint> path = geometry.coordinates().stream()
                    .filter(item -> item.size() >= 2)
                    .map(item -> new GeoPoint(item.get(1), item.get(0), "路径点"))
                    .toList();
            return path.isEmpty() ? Optional.empty() : Optional.of(path);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OsrmResponse(List<OsrmRoute> routes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OsrmRoute(OsrmGeometry geometry) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OsrmGeometry(List<List<Double>> coordinates) {
    }
}
