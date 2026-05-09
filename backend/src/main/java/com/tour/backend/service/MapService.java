package com.tour.backend.service;

import com.tour.backend.model.MapProviderConfig;
import com.tour.backend.model.MapSearchResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;

@Service
public class MapService {

    private final DataStore dataStore;
    private final RestClient restClient;

    @Value("${app.map.tile-url}")
    private String tileUrl;

    @Value("${app.map.attribution}")
    private String attribution;

    @Value("${app.map.search-provider}")
    private String searchProvider;

    @Value("${app.map.issue-report-url}")
    private String issueReportUrl;

    @Value("${app.map.center-name}")
    private String centerName;

    @Value("${app.map.center-lat}")
    private double centerLat;

    @Value("${app.map.center-lon}")
    private double centerLon;

    @Value("${app.map.default-zoom}")
    private int defaultZoom;

    @Value("${app.map.search-url}")
    private String searchUrl;

    public MapService(DataStore dataStore, @Value("${app.map.user-agent}") String userAgent) {
        this.dataStore = dataStore;
        this.restClient = RestClient.builder()
                .defaultHeader("User-Agent", userAgent)
                .build();
    }

    public Map<String, Object> summary() {
        return Map.of(
                "nodeCount", dataStore.graphNodes().size(),
                "edgeCount", dataStore.adjacency().values().stream().mapToInt(List::size).sum(),
                "spotCount", dataStore.spots().size(),
                "facilityCount", dataStore.facilities().size()
        );
    }

    public MapProviderConfig providerConfig() {
        return new MapProviderConfig(
                tileUrl,
                attribution,
                searchProvider,
                issueReportUrl,
                centerName,
                centerLat,
                centerLon,
                defaultZoom
        );
    }

    public Map<String, Object> mapData() {
        return Map.of(
                "nodes", dataStore.graphNodes().values(),
                "edges", dataStore.adjacency().values().stream().flatMap(List::stream).toList(),
                "namedNodes", dataStore.namedNodes(),
                "geoPoints", dataStore.geoPoints(),
                "spots", dataStore.spots(),
                "facilities", dataStore.facilities()
        );
    }

    public List<MapSearchResult> searchPlace(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        try {
            URI uri = UriComponentsBuilder.fromUriString(searchUrl)
                    .queryParam("q", query)
                    .queryParam("format", "jsonv2")
                    .queryParam("limit", 6)
                    .queryParam("addressdetails", 1)
                    .build(true)
                    .toUri();

            NominatimItem[] response = restClient.get()
                    .uri(uri)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(NominatimItem[].class);

            if (response != null && response.length > 0) {
                return List.of(response).stream()
                        .map(item -> new MapSearchResult(
                                item.place_id,
                                item.display_name,
                                Double.parseDouble(item.lat),
                                Double.parseDouble(item.lon),
                                item.category,
                                item.type
                        ))
                        .toList();
            }
        } catch (RestClientException | IllegalArgumentException ignored) {
            // Fall through to local campus search when Nominatim is unavailable.
        }

        return localCampusSearch(query);
    }

    private List<MapSearchResult> localCampusSearch(String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        List<String> keywords = List.of(normalized.split("\\s+|大学|校区|北京|邮电"))
                .stream()
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .toList();

        List<MapSearchResult> results = dataStore.graphNodes().values().stream()
                .filter(node -> matchesNode(node.name(), normalized, keywords))
                .sorted(Comparator.comparingInt(node -> node.name().length()))
                .limit(8)
                .map(node -> {
                    var point = dataStore.geoPointForNode(node.id());
                    return new MapSearchResult(
                            Math.abs(node.id().hashCode()),
                            node.name(),
                            point.lat(),
                            point.lon(),
                            "campus",
                            node.type()
                    );
                })
                .toList();

        if (!results.isEmpty()) {
            return results;
        }

        return List.of(new MapSearchResult(
                Math.abs(centerName.hashCode()),
                centerName,
                centerLat,
                centerLon,
                "campus",
                "center"
        ));
    }

    private boolean matchesNode(String nodeName, String normalizedQuery, List<String> keywords) {
        String normalizedName = nodeName.toLowerCase(Locale.ROOT);
        if (normalizedName.contains(normalizedQuery)) {
            return true;
        }
        return keywords.stream().anyMatch(normalizedName::contains);
    }

    private record NominatimItem(
            long place_id,
            String lat,
            String lon,
            String display_name,
            String category,
            String type
    ) {
    }
}
