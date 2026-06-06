package com.tour.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.tour.backend.model.AmapConfig;
import com.tour.backend.model.AmapPlace;
import com.tour.backend.model.AmapRoutePlan;
import com.tour.backend.model.FoodRatingSummary;
import com.tour.backend.model.GeoPoint;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

@Service
public class AmapService {

    private static final String SCENIC_TYPES = "110000|110100|110101|110102|110103|110104|110105|110106|110200|110201|110202|110203|110204|110205|110206|110207|110208";
    private static final String FOOD_TYPES = "050000";

    private final RestClient restClient;
    private final FoodRatingService foodRatingService;

    @Value("${app.amap.web-service-key}")
    private String webServiceKey;

    @Value("${app.amap.js-api-key}")
    private String jsApiKey;

    @Value("${app.amap.security-js-code}")
    private String securityJsCode;

    @Value("${app.amap.base-url}")
    private String baseUrl;

    @Value("${app.amap.route-base-url}")
    private String routeBaseUrl;

    public AmapService(FoodRatingService foodRatingService) {
        this.foodRatingService = foodRatingService;
        this.restClient = RestClient.builder().build();
    }

    public AmapConfig config() {
        return new AmapConfig(
                jsApiKey,
                securityJsCode,
                webServiceKey != null && !webServiceKey.isBlank(),
                "AMap"
        );
    }

    public List<AmapPlace> search(String keywords, String city, String types, int limit) {
        ensureWebServiceKey();
        URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/place/text")
                .queryParam("key", webServiceKey)
                .queryParam("keywords", blankToDefault(keywords, "热门景点"))
                .queryParam("city", blankToDefault(city, "全国"))
                .queryParam("citylimit", "false")
                .queryParam("types", types == null ? "" : types)
                .queryParam("extensions", "all")
                .queryParam("offset", Math.max(1, Math.min(limit, 25)))
                .queryParam("page", 1)
                .queryParam("output", "JSON")
                .build()
                .toUri();
        return parsePlaces(getJson(uri), limit);
    }

    public List<AmapPlace> scenicPlaces(String keywords, String city, int limit) {
        return search(keywords, city, SCENIC_TYPES, limit);
    }

    public List<AmapPlace> foodPlaces(String keywords, String city, String location, int limit) {
        if (location != null && !location.isBlank()) {
            return around(keywords, location, FOOD_TYPES, limit);
        }
        return search(blankToDefault(keywords, "美食"), city, FOOD_TYPES, limit);
    }

    public List<AmapPlace> around(String keywords, String location, String types, int limit) {
        ensureWebServiceKey();
        URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/place/around")
                .queryParam("key", webServiceKey)
                .queryParam("keywords", keywords == null ? "" : keywords)
                .queryParam("location", location)
                .queryParam("types", types == null ? "" : types)
                .queryParam("radius", 3000)
                .queryParam("sortrule", "distance")
                .queryParam("extensions", "all")
                .queryParam("offset", Math.max(1, Math.min(limit, 25)))
                .queryParam("page", 1)
                .queryParam("output", "JSON")
                .build()
                .toUri();
        return parsePlaces(getJson(uri), limit);
    }

    public AmapRoutePlan walkingRoute(String origin, String destination) {
        ensureWebServiceKey();
        URI uri = UriComponentsBuilder.fromUriString(routeBaseUrl + "/direction/walking")
                .queryParam("key", webServiceKey)
                .queryParam("origin", origin)
                .queryParam("destination", destination)
                .queryParam("show_fields", "cost,polyline")
                .queryParam("output", "JSON")
                .build()
                .toUri();
        JsonNode root = getJson(uri);
        JsonNode path = root.path("route").path("paths").path(0);
        List<GeoPoint> geoPath = new ArrayList<>();
        List<String> instructions = new ArrayList<>();
        for (JsonNode step : path.path("steps")) {
            String instruction = step.path("instruction").asText("");
            if (!instruction.isBlank()) {
                instructions.add(instruction);
            }
            appendPolyline(geoPath, step.path("polyline").asText(""));
        }
        return new AmapRoutePlan(
                "walking",
                path.path("distance").asDouble(0),
                path.path("cost").path("duration").asDouble(path.path("duration").asDouble(0)),
                geoPath,
                instructions
        );
    }

    private JsonNode getJson(URI uri) {
        JsonNode root = restClient.get().uri(uri).accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
        if (root == null || !"1".equals(root.path("status").asText())) {
            String message = root == null ? "高德接口没有返回内容" : root.path("info").asText("高德接口请求失败");
            throw new IllegalStateException(message);
        }
        return root;
    }

    private List<AmapPlace> parsePlaces(JsonNode root, int limit) {
        List<AmapPlace> places = new ArrayList<>();
        for (JsonNode poi : root.path("pois")) {
            if (places.size() >= limit) break;
            String[] point = poi.path("location").asText(",").split(",");
            if (point.length != 2) continue;
            String id = poi.path("id").asText();
            FoodRatingSummary ratingSummary = foodRatingService.summary(id);
            JsonNode biz = poi.path("biz_ext");
            places.add(new AmapPlace(
                    id,
                    poi.path("name").asText(),
                    textValue(poi.path("address")),
                    poi.path("type").asText(),
                    poi.path("typecode").asText(),
                    poi.path("cityname").asText(),
                    poi.path("adname").asText(),
                    parseDouble(point[0]),
                    parseDouble(point[1]),
                    textValue(poi.path("tel")),
                    textValue(poi.path("business_area")),
                    nullableDouble(biz.path("rating")),
                    nullableDouble(biz.path("cost")),
                    textValue(biz.path("opentime")),
                    parsePhotos(poi.path("photos")),
                    ratingSummary == null ? null : ratingSummary.userRating(),
                    ratingSummary == null ? 0 : ratingSummary.userRatingCount()
            ));
        }
        return places;
    }

    private List<String> parsePhotos(JsonNode photos) {
        List<String> result = new ArrayList<>();
        for (JsonNode photo : photos) {
            String url = photo.path("url").asText("");
            if (!url.isBlank()) {
                result.add(url);
            }
        }
        return result;
    }

    private void appendPolyline(List<GeoPoint> geoPath, String polyline) {
        if (polyline == null || polyline.isBlank()) return;
        for (String pair : polyline.split(";")) {
            String[] parts = pair.split(",");
            if (parts.length == 2) {
                geoPath.add(new GeoPoint(parseDouble(parts[1]), parseDouble(parts[0]), "route"));
            }
        }
    }

    private void ensureWebServiceKey() {
        if (webServiceKey == null || webServiceKey.isBlank()) {
            throw new IllegalStateException("请先配置 AMAP_WEB_SERVICE_KEY 后再调用真实高德数据接口");
        }
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String textValue(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || node.isArray() || node.isObject()) {
            return "";
        }
        return node.asText("");
    }

    private Double nullableDouble(JsonNode node) {
        String value = textValue(node);
        return value.isBlank() ? null : parseDouble(value);
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
