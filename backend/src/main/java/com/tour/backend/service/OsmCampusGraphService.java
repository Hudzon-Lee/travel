package com.tour.backend.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Edge;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class OsmCampusGraphService {

    private static final Set<String> ALLOWED_HIGHWAY_TYPES = Set.of(
            "footway", "path", "pedestrian", "steps", "service", "living_street",
            "residential", "unclassified", "tertiary", "secondary", "primary", "cycleway"
    );

    private static final Pattern IMPORTANT_NAME_PATTERN = Pattern.compile(
            "北京邮电大学|沙河校区|图书馆|教学楼|食堂|宿舍|体育|医院|广场|门|站|邮局",
            Pattern.CASE_INSENSITIVE
    );

    private static final List<String> PREFERRED_POI_NAMES = List.of(
            "北京邮电大学（沙河校区）",
            "北京邮电大学沙河校区-南门",
            "西门",
            "小南门",
            "二维码广场",
            "公共教学楼",
            "图书馆",
            "北京邮电大学沙河校区南区食堂",
            "风味食堂",
            "沙河校医院",
            "沙河站",
            "沙河高教园站"
    );

    private final RestClient restClient;

    @Value("${app.map.overpass-url:https://overpass-api.de/api/interpreter}")
    private String overpassUrl;

    @Value("${app.map.center-lat}")
    private double centerLat;

    @Value("${app.map.center-lon}")
    private double centerLon;

    @Value("${app.map.graph-radius-meters:1000}")
    private int graphRadiusMeters;

    public OsmCampusGraphService(@Value("${app.map.user-agent}") String userAgent) {
        this.restClient = RestClient.builder()
                .defaultHeader("User-Agent", userAgent)
                .build();
    }

    public Optional<CampusGraph> loadCampusGraph() {
        try {
            OverpassResponse roads = runQuery(roadQuery());
            OverpassResponse pois = runQuery(pointOfInterestQuery());
            CampusGraph graph = buildGraph(roads, pois);
            if (graph.nodes().isEmpty() || graph.edges().isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(graph);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private OverpassResponse runQuery(String query) {
        OverpassResponse response = restClient.post()
                .uri(overpassUrl)
                .contentType(MediaType.TEXT_PLAIN)
                .accept(MediaType.APPLICATION_JSON)
                .body(query)
                .retrieve()
                .body(OverpassResponse.class);
        return response == null ? new OverpassResponse(List.of()) : response;
    }

    private String roadQuery() {
        return """
                [out:json][timeout:25];
                (
                  way(around:%d,%.5f,%.5f)[highway~"^(footway|path|pedestrian|steps|service|living_street|residential|unclassified|tertiary|secondary|primary|cycleway)$"];
                );
                out body;
                >;
                out skel qt;
                """.formatted(graphRadiusMeters, centerLat, centerLon);
    }

    private String pointOfInterestQuery() {
        return """
                [out:json][timeout:25];
                (
                  node(around:%d,%.5f,%.5f)[name];
                  way(around:%d,%.5f,%.5f)[name];
                );
                out tags center;
                """.formatted(graphRadiusMeters, centerLat, centerLon, graphRadiusMeters, centerLat, centerLon);
    }

    private CampusGraph buildGraph(OverpassResponse roadResponse, OverpassResponse poiResponse) {
        Map<Long, NodeCoordinate> rawNodes = roadResponse.elements().stream()
                .filter(element -> "node".equals(element.type()) && element.lat() != null && element.lon() != null)
                .collect(Collectors.toMap(OverpassElement::id, element -> new NodeCoordinate(element.id(), element.lat(), element.lon())));

        List<OverpassElement> roadWays = roadResponse.elements().stream()
                .filter(element -> "way".equals(element.type()))
                .filter(element -> element.tags() != null && ALLOWED_HIGHWAY_TYPES.contains(element.tags().get("highway")))
                .filter(element -> element.nodes() != null && element.nodes().size() >= 2)
                .toList();

        if (roadWays.isEmpty() || rawNodes.isEmpty()) {
            return new CampusGraph(List.of(), List.of(), Map.of(), Map.of());
        }

        Map<Long, Set<Long>> roadNeighbors = new HashMap<>();
        Map<Long, Set<String>> roadNames = new HashMap<>();
        for (OverpassElement way : roadWays) {
            String wayName = readableWayName(way);
            List<Long> nodeIds = validNodeSequence(way.nodes(), rawNodes);
            for (int i = 0; i < nodeIds.size() - 1; i++) {
                long from = nodeIds.get(i);
                long to = nodeIds.get(i + 1);
                roadNeighbors.computeIfAbsent(from, ignored -> new LinkedHashSet<>()).add(to);
                roadNeighbors.computeIfAbsent(to, ignored -> new LinkedHashSet<>()).add(from);
                if (!wayName.isBlank()) {
                    roadNames.computeIfAbsent(from, ignored -> new LinkedHashSet<>()).add(wayName);
                    roadNames.computeIfAbsent(to, ignored -> new LinkedHashSet<>()).add(wayName);
                }
            }
        }

        List<PointOfInterest> importantPoints = prioritizePois(poiResponse.elements().stream()
                .map(this::toPointOfInterest)
                .flatMap(Optional::stream)
                .filter(this::isImportantPoi)
                .sorted(Comparator.comparingInt(this::poiPriority).reversed())
                .distinct()
                .toList());

        Map<String, GeoPoint> geoPoints = new LinkedHashMap<>();
        Map<Long, String> roadNodeIdMapping = new LinkedHashMap<>();
        Map<String, GraphNode> graphNodeMap = new LinkedHashMap<>();

        Bounds bounds = boundsFor(rawNodes.values(), importantPoints.stream().map(PointOfInterest::geoPoint).toList());
        int junctionCounter = 1;
        for (NodeCoordinate coordinate : rawNodes.values()) {
            long roadNodeId = coordinate.id();
            String graphId = "R" + roadNodeId;
            roadNodeIdMapping.put(roadNodeId, graphId);
            String label = buildJunctionLabel(roadNames.getOrDefault(roadNodeId, Set.of()), junctionCounter++);
            GraphNode graphNode = new GraphNode(
                    graphId,
                    label,
                    "junction",
                    toCoordinate(coordinate.lat(), coordinate.lon(), bounds),
                    "1F"
            );
            graphNodeMap.put(graphId, graphNode);
            geoPoints.put(graphId, new GeoPoint(coordinate.lat(), coordinate.lon(), label));
        }

        Map<String, Edge> edgeMap = new LinkedHashMap<>();
        for (OverpassElement way : roadWays) {
            addWayEdges(way, rawNodes, roadNodeIdMapping, edgeMap);
        }

        Map<String, String> namedNodes = new LinkedHashMap<>();
        int poiCounter = 1;
        for (PointOfInterest point : importantPoints) {
            Optional<NodeCoordinate> nearestNode = nearestRoadNode(point.geoPoint(), rawNodes.values());
            if (nearestNode.isEmpty()) {
                continue;
            }
            String roadGraphId = roadNodeIdMapping.get(nearestNode.get().id());
            if (roadGraphId == null) {
                continue;
            }
            String pointId = "P" + poiCounter++;
            GraphNode graphNode = new GraphNode(
                    pointId,
                    point.name(),
                    classifyPoiType(point),
                    toCoordinate(point.geoPoint().lat(), point.geoPoint().lon(), bounds),
                    "1F"
            );
            graphNodeMap.put(pointId, graphNode);
            geoPoints.put(pointId, point.geoPoint());
            namedNodes.put(point.name(), pointId);
            addPoiConnector(pointId, roadGraphId, point.geoPoint(), geoPoints.get(roadGraphId), edgeMap);
        }

        return new CampusGraph(
                new ArrayList<>(graphNodeMap.values()),
                new ArrayList<>(edgeMap.values()),
                geoPoints,
                namedNodes
        );
    }

    private Optional<PointOfInterest> toPointOfInterest(OverpassElement element) {
        String name = readableName(element);
        if (name.isBlank()) {
            return Optional.empty();
        }
        Double lat = element.lat();
        Double lon = element.lon();
        if (lat == null || lon == null) {
            if (element.center() == null || element.center().lat() == null || element.center().lon() == null) {
                return Optional.empty();
            }
            lat = element.center().lat();
            lon = element.center().lon();
        }
        return Optional.of(new PointOfInterest(
                element.id(),
                name,
                new GeoPoint(lat, lon, name),
                element.tags() == null ? Map.of() : element.tags()
        ));
    }

    private boolean isImportantPoi(PointOfInterest point) {
        Map<String, String> tags = point.tags();
        String name = point.name();
        if (IMPORTANT_NAME_PATTERN.matcher(name).find()) {
            return true;
        }
        return "library".equals(tags.get("amenity"))
                || "hospital".equals(tags.get("amenity"))
                || "restaurant".equals(tags.get("amenity"))
                || "post_office".equals(tags.get("amenity"))
                || "station".equals(tags.get("public_transport"))
                || "station".equals(tags.get("railway"))
                || tags.containsKey("entrance")
                || "stadium".equals(tags.get("leisure"))
                || "university".equals(tags.get("building"))
                || "university".equals(tags.get("amenity"));
    }

    private int poiPriority(PointOfInterest point) {
        String name = point.name();
        Map<String, String> tags = point.tags();
        int score = 0;
        if (name.contains("北京邮电大学")) score += 8;
        if (name.contains("图书馆")) score += 7;
        if (name.contains("教学楼")) score += 6;
        if (name.contains("食堂")) score += 6;
        if (name.contains("门")) score += 6;
        if (name.contains("站")) score += 5;
        if (name.contains("医院")) score += 5;
        if (name.contains("广场")) score += 4;
        if ("library".equals(tags.get("amenity"))) score += 7;
        if ("hospital".equals(tags.get("amenity")) || "hospital".equals(tags.get("building"))) score += 6;
        if ("station".equals(tags.get("public_transport")) || "station".equals(tags.get("railway"))) score += 6;
        if (tags.containsKey("entrance")) score += 5;
        return score;
    }

    private String classifyPoiType(PointOfInterest point) {
        String name = point.name();
        Map<String, String> tags = point.tags();
        if (name.contains("门") || tags.containsKey("entrance")) {
            return "gate";
        }
        if (name.contains("站") || "station".equals(tags.get("public_transport")) || "station".equals(tags.get("railway"))) {
            return "station";
        }
        if (name.contains("食堂") || "restaurant".equals(tags.get("amenity"))) {
            return "canteen";
        }
        if (name.contains("医院") || "hospital".equals(tags.get("amenity")) || "hospital".equals(tags.get("building"))) {
            return "hospital";
        }
        if (name.contains("广场")) {
            return "square";
        }
        return "building";
    }

    private String buildJunctionLabel(Set<String> roadNames, int index) {
        List<String> names = roadNames.stream()
                .filter(name -> !name.isBlank())
                .limit(2)
                .toList();
        if (names.size() >= 2) {
            return names.get(0) + " / " + names.get(1) + " 路口";
        }
        if (names.size() == 1) {
            return names.get(0) + " 节点";
        }
        return "道路节点" + index;
    }

    private String readableWayName(OverpassElement way) {
        if (way.tags() == null) {
            return "";
        }
        return firstNonBlank(way.tags().get("name:zh"), way.tags().get("name"), way.tags().get("ref"));
    }

    private String readableName(OverpassElement element) {
        if (element.tags() == null) {
            return "";
        }
        return firstNonBlank(
                element.tags().get("name:zh"),
                element.tags().get("name:zh-Hans"),
                element.tags().get("name"),
                element.tags().get("ref")
        );
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private List<Long> validNodeSequence(List<Long> source, Map<Long, NodeCoordinate> knownNodes) {
        return source.stream().filter(knownNodes::containsKey).toList();
    }

    private void addWayEdges(
            OverpassElement way,
            Map<Long, NodeCoordinate> rawNodes,
            Map<Long, String> roadNodeIdMapping,
            Map<String, Edge> edgeMap
    ) {
        List<Long> nodeIds = validNodeSequence(way.nodes(), rawNodes);
        if (nodeIds.size() < 2) {
            return;
        }
        for (int i = 1; i < nodeIds.size(); i++) {
            long previous = nodeIds.get(i - 1);
            long current = nodeIds.get(i);
            addRoadEdge(
                    roadNodeIdMapping.get(previous),
                    roadNodeIdMapping.get(current),
                    way.tags(),
                    distanceMeters(rawNodes.get(previous), rawNodes.get(current)),
                    edgeMap
            );
        }
    }

    private void addRoadEdge(String from, String to, Map<String, String> tags, double distance, Map<String, Edge> edgeMap) {
        String roadType = classifyRoad(tags == null ? null : tags.get("highway"));
        double speed = switch (roadType) {
            case "bike" -> 9.0;
            case "shuttle" -> 12.0;
            default -> 4.5;
        };
        boolean bidirectional = true;
        mergeEdge(edgeMap, new Edge(from, to, distance, 1.0, speed, roadType, bidirectional));
        if (bidirectional) {
            mergeEdge(edgeMap, new Edge(to, from, distance, 1.0, speed, roadType, bidirectional));
        }
    }

    private void addPoiConnector(String poiId, String roadNodeId, GeoPoint poi, GeoPoint road, Map<String, Edge> edgeMap) {
        double distance = Math.max(5, distanceMeters(poi.lat(), poi.lon(), road.lat(), road.lon()));
        Edge forward = new Edge(poiId, roadNodeId, distance, 1.0, 4.5, "walking", true);
        Edge backward = new Edge(roadNodeId, poiId, distance, 1.0, 4.5, "walking", true);
        mergeEdge(edgeMap, forward);
        mergeEdge(edgeMap, backward);
    }

    private void mergeEdge(Map<String, Edge> edgeMap, Edge edge) {
        String key = edge.from() + "->" + edge.to();
        Edge existing = edgeMap.get(key);
        if (existing == null || edge.distance() < existing.distance()) {
            edgeMap.put(key, edge);
        }
    }

    private String classifyRoad(String highway) {
        if (highway == null) {
            return "walking";
        }
        return switch (highway) {
            case "cycleway" -> "bike";
            case "primary", "secondary", "tertiary", "residential", "service", "living_street", "unclassified" -> "shuttle";
            default -> "walking";
        };
    }

    private Optional<NodeCoordinate> nearestRoadNode(GeoPoint point, Collection<NodeCoordinate> coordinates) {
        return coordinates.stream()
                .min(Comparator.comparingDouble(coordinate -> distanceMeters(point.lat(), point.lon(), coordinate.lat(), coordinate.lon())));
    }

    private Coordinate toCoordinate(double lat, double lon, Bounds bounds) {
        double width = 160;
        double height = 120;
        double x = 10 + ((lon - bounds.minLon()) / Math.max(bounds.maxLon() - bounds.minLon(), 1e-6)) * width;
        double y = 10 + ((bounds.maxLat() - lat) / Math.max(bounds.maxLat() - bounds.minLat(), 1e-6)) * height;
        return new Coordinate(x, y);
    }

    private Bounds boundsFor(Collection<NodeCoordinate> roadNodes, Collection<GeoPoint> poiPoints) {
        List<Double> lats = new ArrayList<>();
        List<Double> lons = new ArrayList<>();
        for (NodeCoordinate node : roadNodes) {
            lats.add(node.lat());
            lons.add(node.lon());
        }
        for (GeoPoint point : poiPoints) {
            lats.add(point.lat());
            lons.add(point.lon());
        }
        return new Bounds(
                lats.stream().min(Double::compareTo).orElse(centerLat - 0.01),
                lats.stream().max(Double::compareTo).orElse(centerLat + 0.01),
                lons.stream().min(Double::compareTo).orElse(centerLon - 0.01),
                lons.stream().max(Double::compareTo).orElse(centerLon + 0.01)
        );
    }

    private double distanceMeters(NodeCoordinate a, NodeCoordinate b) {
        return distanceMeters(a.lat(), a.lon(), b.lat(), b.lon());
    }

    private double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double earthRadius = 6371000;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double sinLat = Math.sin(dLat / 2);
        double sinLon = Math.sin(dLon / 2);
        double value = sinLat * sinLat
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * sinLon * sinLon;
        double arc = 2 * Math.atan2(Math.sqrt(value), Math.sqrt(1 - value));
        return earthRadius * arc;
    }

    private List<PointOfInterest> prioritizePois(List<PointOfInterest> candidates) {
        Map<String, PointOfInterest> selected = new LinkedHashMap<>();
        for (String preferredName : PREFERRED_POI_NAMES) {
            candidates.stream()
                    .filter(point -> point.name().contains(preferredName) || preferredName.contains(point.name()))
                    .findFirst()
                    .ifPresent(point -> selected.putIfAbsent(point.name(), point));
        }
        candidates.stream()
                .sorted(Comparator.comparingInt(this::poiPriority).reversed())
                .forEach(point -> {
                    if (selected.size() < 20) {
                        selected.putIfAbsent(point.name(), point);
                    }
                });
        return new ArrayList<>(selected.values());
    }

    public record CampusGraph(
            List<GraphNode> nodes,
            List<Edge> edges,
            Map<String, GeoPoint> geoPoints,
            Map<String, String> namedNodes
    ) {
    }

    private record Bounds(double minLat, double maxLat, double minLon, double maxLon) {
    }

    private record PointOfInterest(long id, String name, GeoPoint geoPoint, Map<String, String> tags) {
    }

    private record NodeCoordinate(long id, double lat, double lon) {
        NodeCoordinate(double lat, double lon) {
            this(-1, lat, lon);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OverpassResponse(List<OverpassElement> elements) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OverpassElement(
            String type,
            long id,
            Double lat,
            Double lon,
            List<Long> nodes,
            Map<String, String> tags,
            Center center
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Center(Double lat, Double lon) {
    }
}
