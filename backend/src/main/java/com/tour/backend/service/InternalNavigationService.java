package com.tour.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Edge;
import com.tour.backend.model.Facility;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import com.tour.backend.model.InternalRouteRequest;
import com.tour.backend.model.InternalSiteResolveRequest;
import com.tour.backend.model.RoutePlanResponse;
import com.tour.backend.model.RouteSegment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

@Service
public class InternalNavigationService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Map<String, InternalSiteData> sites = new LinkedHashMap<>();

    @Value("${app.map.overpass-url:https://overpass-api.de/api/interpreter}")
    private String overpassUrl;

    @Value("${app.internal.graph-radius-meters:900}")
    private int graphRadiusMeters;

    public InternalNavigationService(@Value("${app.map.user-agent}") String userAgent, ObjectMapper objectMapper) {
        this.restClient = RestClient.builder()
                .defaultHeader("User-Agent", userAgent)
                .build();
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> resolve(InternalSiteResolveRequest request) {
        String siteId = siteId(request.name(), request.lat(), request.lon());
        InternalSiteData existing = sites.get(siteId);
        if (existing != null && !"failed".equals(existing.status())) {
            return siteSummary(existing);
        }
        InternalSiteData imported = importFromOverpass(siteId, request);
        sites.put(siteId, imported);
        return siteSummary(imported);
    }

    public Map<String, Object> map(String siteId) {
        InternalSiteData site = requireSite(siteId);
        return Map.of(
                "site", siteSummary(site),
                "nodes", site.nodes().values(),
                "edges", site.edges(),
                "facilities", site.facilities(),
                "geoPoints", site.geoPoints(),
                "quality", site.quality()
        );
    }

    public RoutePlanResponse route(String siteId, InternalRouteRequest request) {
        InternalSiteData site = requireSite(siteId);
        List<String> targets = request.targetNodeIds() == null ? List.of() : request.targetNodeIds().stream().filter(item -> item != null && !item.isBlank()).toList();
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("至少需要选择一个内部目标点");
        }
        List<String> order = buildVisitOrder(site, request.startNodeId(), targets, request.returnToStart(), request.strategy(), request.mode());
        List<GraphNode> path = new ArrayList<>();
        List<RouteSegment> segments = new ArrayList<>();
        double totalDistance = 0;
        double totalMinutes = 0;
        double walkingDistance = 0;
        double bikeDistance = 0;
        double shuttleDistance = 0;

        for (int i = 0; i < order.size() - 1; i++) {
            PathResult result = shortestPath(site, order.get(i), order.get(i + 1), request.strategy(), request.mode(), request.algorithm());
            if (path.isEmpty()) {
                path.addAll(result.nodes());
            } else {
                path.addAll(result.nodes().subList(1, result.nodes().size()));
            }
            segments.addAll(result.segments());
            totalDistance += result.totalDistance();
            totalMinutes += result.totalMinutes();
            walkingDistance += result.walkingDistance();
            bikeDistance += result.bikeDistance();
            shuttleDistance += result.shuttleDistance();
        }

        return new RoutePlanResponse(
                defaultValue(request.strategy(), "distance") + "/" + defaultValue(request.mode(), "walking"),
                defaultValue(request.algorithm(), "astar"),
                totalDistance,
                totalMinutes,
                path,
                segments,
                order,
                buildInstructions(path, segments),
                path.stream().map(node -> site.geoPoints().get(node.id())).filter(point -> point != null).toList(),
                walkingDistance,
                bikeDistance,
                shuttleDistance
        );
    }

    public List<Map<String, Object>> nearby(String siteId, String startNodeId, String category, String keyword, int limit) {
        InternalSiteData site = requireSite(siteId);
        Map<String, Double> distances = dijkstra(site, startNodeId, "distance", "walking");
        return site.facilities().stream()
                .filter(facility -> category == null || category.isBlank() || facility.category().equalsIgnoreCase(category))
                .filter(facility -> keyword == null || keyword.isBlank() || facility.name().contains(keyword))
                .sorted(Comparator.comparingDouble(facility -> distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE)))
                .limit(limit)
                .map(facility -> Map.<String, Object>of(
                        "facility", facility,
                        "distance", distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE),
                        "distanceType", "network"
                ))
                .toList();
    }

    private InternalSiteData importFromOverpass(String siteId, InternalSiteResolveRequest request) {
        try {
            JsonNode root = fetchOverpass(request.lat(), request.lon());
            return buildSite(siteId, request, root);
        } catch (Exception exception) {
            return new InternalSiteData(
                    siteId,
                    request.name(),
                    request.city() == null ? "" : request.city(),
                    request.lat(),
                    request.lon(),
                    "failed",
                    Map.of("message", "Overpass 数据抓取失败: " + exception.getMessage()),
                    Map.of(),
                    List.of(),
                    List.of(),
                    Map.of()
            );
        }
    }

    private JsonNode fetchOverpass(double lat, double lon) throws Exception {
        String query = """
                [out:json][timeout:25];
                (
                  way(around:%d,%.6f,%.6f)[highway~"^(footway|path|pedestrian|steps|service|living_street|cycleway|residential|unclassified)$"];
                  node(around:%d,%.6f,%.6f)[amenity];
                  node(around:%d,%.6f,%.6f)[tourism];
                  node(around:%d,%.6f,%.6f)[shop];
                  way(around:%d,%.6f,%.6f)[building];
                  relation(around:%d,%.6f,%.6f)[tourism];
                  relation(around:%d,%.6f,%.6f)[leisure];
                );
                out body center;
                >;
                out skel qt;
                """.formatted(
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon,
                graphRadiusMeters, lat, lon
        );
        String response = restClient.post()
                .uri(overpassUrl)
                .contentType(MediaType.TEXT_PLAIN)
                .accept(MediaType.APPLICATION_JSON)
                .body(query)
                .retrieve()
                .body(String.class);
        return objectMapper.readTree(response == null ? "{}" : response);
    }

    private InternalSiteData buildSite(String siteId, InternalSiteResolveRequest request, JsonNode root) {
        Map<Long, RawNode> rawNodes = new LinkedHashMap<>();
        List<JsonNode> ways = new ArrayList<>();
        List<JsonNode> poiNodes = new ArrayList<>();
        for (JsonNode element : root.path("elements")) {
            String type = element.path("type").asText();
            if ("node".equals(type) && element.has("lat") && element.has("lon")) {
                RawNode raw = new RawNode(element.path("id").asLong(), element.path("lat").asDouble(), element.path("lon").asDouble());
                rawNodes.put(raw.id(), raw);
                if (element.has("tags")) {
                    poiNodes.add(element);
                }
            } else if ("way".equals(type) && element.has("nodes")) {
                ways.add(element);
            }
        }

        Bounds bounds = boundsFor(rawNodes.values(), request.lat(), request.lon());
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, GeoPoint> geoPoints = new LinkedHashMap<>();
        Map<Long, String> roadMapping = new HashMap<>();
        for (RawNode raw : rawNodes.values()) {
            String graphId = "R" + raw.id();
            roadMapping.put(raw.id(), graphId);
            GraphNode node = new GraphNode(graphId, "道路节点" + raw.id(), "junction", toCoordinate(raw.lat(), raw.lon(), bounds), "1F");
            nodes.put(graphId, node);
            geoPoints.put(graphId, new GeoPoint(raw.lat(), raw.lon(), node.name()));
        }

        Map<String, Edge> edgeMap = new LinkedHashMap<>();
        for (JsonNode way : ways) {
            JsonNode wayNodes = way.path("nodes");
            for (int i = 0; i < wayNodes.size() - 1; i++) {
                RawNode from = rawNodes.get(wayNodes.get(i).asLong());
                RawNode to = rawNodes.get(wayNodes.get(i + 1).asLong());
                if (from == null || to == null) {
                    continue;
                }
                addEdge(edgeMap, roadMapping.get(from.id()), roadMapping.get(to.id()), distanceMeters(from.lat(), from.lon(), to.lat(), to.lon()), roadType(way.path("tags").path("highway").asText("footway")));
            }
        }

        List<Facility> facilities = new ArrayList<>();
        int poiIndex = 1;
        for (JsonNode poi : poiNodes) {
            String name = readableName(poi.path("tags"), "设施" + poiIndex);
            String category = categoryFor(poi.path("tags"));
            double lat = poi.path("lat").asDouble();
            double lon = poi.path("lon").asDouble();
            Optional<String> nearest = nearestRoadNode(geoPoints, lat, lon);
            if (nearest.isEmpty()) {
                continue;
            }
            String id = "P" + poiIndex++;
            GraphNode node = new GraphNode(id, name, "facility", toCoordinate(lat, lon, bounds), "1F");
            nodes.put(id, node);
            geoPoints.put(id, new GeoPoint(lat, lon, name));
            double connectorDistance = distanceMeters(lat, lon, geoPoints.get(nearest.get()).lat(), geoPoints.get(nearest.get()).lon());
            addEdge(edgeMap, id, nearest.get(), Math.max(3, connectorDistance), "walking");
            facilities.add(new Facility(id, name, category, id, node.coordinate()));
        }

        NavigableGraph navigableGraph = largestComponent(nodes, new ArrayList<>(edgeMap.values()), facilities, geoPoints);
        nodes = navigableGraph.nodes();
        List<Edge> edges = navigableGraph.edges();
        facilities = navigableGraph.facilities();
        geoPoints = navigableGraph.geoPoints();
        Map<String, Object> quality = quality(nodes, edges, facilities);
        String status = ((Number) quality.get("edgeCount")).intValue() >= 40 && ((Number) quality.get("facilityCount")).intValue() >= 5
                ? "ready"
                : "insufficient";
        return new InternalSiteData(
                siteId,
                request.name(),
                request.city() == null ? "" : request.city(),
                request.lat(),
                request.lon(),
                status,
                quality,
                nodes,
                edges,
                facilities,
                geoPoints
        );
    }

    private void addEdge(Map<String, Edge> edgeMap, String from, String to, double distance, String roadType) {
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        double speed = "bike".equals(roadType) ? 9.0 : "steps".equals(roadType) ? 2.2 : 4.5;
        Edge forward = new Edge(from, to, distance, 1.0, speed, roadType, true);
        Edge backward = new Edge(to, from, distance, 1.0, speed, roadType, true);
        edgeMap.putIfAbsent(from + "->" + to, forward);
        edgeMap.putIfAbsent(to + "->" + from, backward);
    }

    private List<String> buildVisitOrder(InternalSiteData site, String start, List<String> targets, boolean returnToStart, String strategy, String mode) {
        List<String> remaining = new ArrayList<>(targets);
        List<String> order = new ArrayList<>();
        order.add(start);
        String current = start;
        while (!remaining.isEmpty()) {
            String anchor = current;
            String next = remaining.stream()
                    .min(Comparator.comparingDouble(target -> dijkstra(site, anchor, strategy, mode).getOrDefault(target, Double.MAX_VALUE / 4)))
                    .orElseThrow();
            order.add(next);
            remaining.remove(next);
            current = next;
        }
        if (returnToStart) {
            order.add(start);
        }
        return order;
    }

    private PathResult shortestPath(InternalSiteData site, String start, String end, String strategy, String mode, String algorithm) {
        Map<String, Double> cost = new HashMap<>();
        Map<String, String> parent = new HashMap<>();
        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::score));
        String resolvedAlgorithm = defaultValue(algorithm, "astar");
        cost.put(start, 0.0);
        queue.offer(new NodeScore(start, 0));
        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (!"astar".equalsIgnoreCase(resolvedAlgorithm) && current.score() > cost.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            if (current.nodeId().equals(end)) {
                break;
            }
            for (Edge edge : adjacency(site).getOrDefault(current.nodeId(), List.of())) {
                if (!edgeAllowed(edge, mode)) {
                    continue;
                }
                double next = cost.get(current.nodeId()) + edgeWeight(edge, strategy);
                if (next < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), next);
                    parent.put(edge.to(), current.nodeId());
                    double priority = next + ("astar".equalsIgnoreCase(resolvedAlgorithm) ? heuristic(site, edge.to(), end) : 0);
                    queue.offer(new NodeScore(edge.to(), priority));
                }
            }
        }
        if (!cost.containsKey(end) && !start.equals(end)) {
            throw new IllegalArgumentException("公开内部路网中起终点不连通");
        }
        List<String> ids = new ArrayList<>();
        String current = end;
        while (current != null) {
            ids.add(current);
            current = parent.get(current);
        }
        java.util.Collections.reverse(ids);
        List<GraphNode> nodes = ids.stream().map(site.nodes()::get).toList();
        List<RouteSegment> segments = new ArrayList<>();
        double distance = 0;
        double minutes = 0;
        double walking = 0;
        double bike = 0;
        double shuttle = 0;
        for (int i = 0; i < ids.size() - 1; i++) {
            Edge edge = findEdge(site, ids.get(i), ids.get(i + 1));
            double edgeMinutes = edge.distance() / Math.max(edge.idealSpeed(), 0.1) * edge.congestion();
            segments.add(new RouteSegment(edge.from(), edge.to(), edge.distance(), edgeMinutes, edge.roadType()));
            distance += edge.distance();
            minutes += edgeMinutes;
            if ("bike".equals(edge.roadType())) {
                bike += edge.distance();
            } else if ("shuttle".equals(edge.roadType())) {
                shuttle += edge.distance();
            } else {
                walking += edge.distance();
            }
        }
        return new PathResult(nodes, segments, distance, minutes, walking, bike, shuttle);
    }

    private Map<String, Double> dijkstra(InternalSiteData site, String start, String strategy, String mode) {
        Map<String, Double> cost = new HashMap<>();
        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::score));
        cost.put(start, 0.0);
        queue.offer(new NodeScore(start, 0));
        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (current.score() > cost.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            for (Edge edge : adjacency(site).getOrDefault(current.nodeId(), List.of())) {
                if (!edgeAllowed(edge, mode)) {
                    continue;
                }
                double next = cost.get(current.nodeId()) + edgeWeight(edge, strategy);
                if (next < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), next);
                    queue.offer(new NodeScore(edge.to(), next));
                }
            }
        }
        return cost;
    }

    private Map<String, List<Edge>> adjacency(InternalSiteData site) {
        Map<String, List<Edge>> adjacency = new HashMap<>();
        for (Edge edge : site.edges()) {
            adjacency.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge);
        }
        return adjacency;
    }

    private Edge findEdge(InternalSiteData site, String from, String to) {
        return site.edges().stream().filter(edge -> edge.from().equals(from) && edge.to().equals(to)).findFirst().orElseThrow();
    }

    private boolean edgeAllowed(Edge edge, String mode) {
        String resolvedMode = defaultValue(mode, "walking").toLowerCase(Locale.ROOT);
        String roadType = edge.roadType() == null ? "walking" : edge.roadType().toLowerCase(Locale.ROOT);
        return switch (resolvedMode) {
            case "bike" -> Set.of("bike", "walking", "service").contains(roadType);
            case "hybrid" -> true;
            default -> Set.of("walking", "steps", "service", "bike").contains(roadType);
        };
    }

    private double edgeWeight(Edge edge, String strategy) {
        if ("time".equalsIgnoreCase(defaultValue(strategy, "distance"))) {
            return edge.distance() / Math.max(edge.idealSpeed(), 0.1) * edge.congestion();
        }
        return edge.distance();
    }

    private double heuristic(InternalSiteData site, String from, String to) {
        GeoPoint a = site.geoPoints().get(from);
        GeoPoint b = site.geoPoints().get(to);
        if (a == null || b == null) {
            return 0;
        }
        return distanceMeters(a.lat(), a.lon(), b.lat(), b.lon());
    }

    private List<String> buildInstructions(List<GraphNode> nodes, List<RouteSegment> segments) {
        if (nodes.isEmpty()) {
            return List.of();
        }
        List<String> instructions = new ArrayList<>();
        instructions.add("从 " + nodes.get(0).name() + " 出发");
        for (int i = 0; i < segments.size(); i++) {
            RouteSegment segment = segments.get(i);
            GraphNode target = nodes.get(i + 1);
            instructions.add("沿" + modeText(segment.roadType()) + "前进 " + Math.round(segment.distance()) + " 米，到达 " + target.name());
        }
        instructions.add("已到达 " + nodes.get(nodes.size() - 1).name());
        return instructions;
    }

    private InternalSiteData requireSite(String siteId) {
        InternalSiteData site = sites.get(siteId);
        if (site == null) {
            throw new IllegalArgumentException("内部地图尚未构建: " + siteId);
        }
        return site;
    }

    private Map<String, Object> siteSummary(InternalSiteData site) {
        return Map.of(
                "siteId", site.siteId(),
                "name", site.name(),
                "city", site.city(),
                "lat", site.lat(),
                "lon", site.lon(),
                "status", site.status(),
                "canNavigate", "ready".equals(site.status()),
                "quality", site.quality()
        );
    }

    private Map<String, Object> quality(Map<String, GraphNode> nodes, List<Edge> edges, List<Facility> facilities) {
        long namedNodeCount = nodes.values().stream().filter(node -> !"junction".equals(node.type())).count();
        long categoryCount = facilities.stream().map(Facility::category).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)).size();
        return Map.of(
                "nodeCount", nodes.size(),
                "edgeCount", edges.size(),
                "namedNodeCount", namedNodeCount,
                "facilityCount", facilities.size(),
                "facilityCategoryCount", categoryCount,
                "source", "OpenStreetMap Overpass"
        );
    }

    private NavigableGraph largestComponent(Map<String, GraphNode> nodes, List<Edge> edges, List<Facility> facilities, Map<String, GeoPoint> geoPoints) {
        Map<String, List<String>> graph = new HashMap<>();
        for (Edge edge : edges) {
            graph.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge.to());
            graph.computeIfAbsent(edge.to(), ignored -> new ArrayList<>()).add(edge.from());
        }
        Set<String> visited = new java.util.HashSet<>();
        Set<String> largest = new java.util.HashSet<>();
        for (String nodeId : nodes.keySet()) {
            if (visited.contains(nodeId)) {
                continue;
            }
            Set<String> component = new java.util.HashSet<>();
            java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
            queue.offer(nodeId);
            visited.add(nodeId);
            while (!queue.isEmpty()) {
                String current = queue.poll();
                component.add(current);
                for (String next : graph.getOrDefault(current, List.of())) {
                    if (visited.add(next)) {
                        queue.offer(next);
                    }
                }
            }
            if (component.size() > largest.size()) {
                largest = component;
            }
        }
        Set<String> keep = largest;
        Map<String, GraphNode> filteredNodes = new LinkedHashMap<>();
        nodes.forEach((id, node) -> {
            if (keep.contains(id)) {
                filteredNodes.put(id, node);
            }
        });
        List<Edge> filteredEdges = edges.stream()
                .filter(edge -> keep.contains(edge.from()) && keep.contains(edge.to()))
                .toList();
        List<Facility> filteredFacilities = facilities.stream()
                .filter(facility -> keep.contains(facility.nearNodeId()))
                .toList();
        Map<String, GeoPoint> filteredGeoPoints = new LinkedHashMap<>();
        geoPoints.forEach((id, point) -> {
            if (keep.contains(id)) {
                filteredGeoPoints.put(id, point);
            }
        });
        return new NavigableGraph(filteredNodes, filteredEdges, filteredFacilities, filteredGeoPoints);
    }

    private Optional<String> nearestRoadNode(Map<String, GeoPoint> geoPoints, double lat, double lon) {
        return geoPoints.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith("R"))
                .min(Comparator.comparingDouble(entry -> distanceMeters(lat, lon, entry.getValue().lat(), entry.getValue().lon())))
                .map(Map.Entry::getKey);
    }

    private String roadType(String highway) {
        return switch (highway) {
            case "cycleway" -> "bike";
            case "steps" -> "steps";
            case "service", "living_street", "residential", "unclassified" -> "service";
            default -> "walking";
        };
    }

    private String categoryFor(JsonNode tags) {
        if (tags.has("amenity")) {
            return switch (tags.path("amenity").asText()) {
                case "toilets" -> "卫生间";
                case "restaurant", "fast_food", "food_court" -> "餐厅";
                case "cafe" -> "咖啡店";
                case "parking" -> "停车场";
                case "library" -> "图书馆";
                case "drinking_water" -> "饮水点";
                default -> tags.path("amenity").asText();
            };
        }
        if (tags.has("shop")) {
            return "商店";
        }
        if (tags.has("tourism")) {
            return "景点";
        }
        return "设施";
    }

    private String readableName(JsonNode tags, String fallback) {
        for (String key : List.of("name:zh", "name:zh-Hans", "name", "operator")) {
            if (tags.has(key) && !tags.path(key).asText().isBlank()) {
                return tags.path(key).asText();
            }
        }
        return fallback;
    }

    private Coordinate toCoordinate(double lat, double lon, Bounds bounds) {
        double x = ((lon - bounds.minLon()) / Math.max(bounds.maxLon() - bounds.minLon(), 1e-6)) * 180 + 10;
        double y = ((bounds.maxLat() - lat) / Math.max(bounds.maxLat() - bounds.minLat(), 1e-6)) * 120 + 10;
        return new Coordinate(x, y);
    }

    private Bounds boundsFor(Iterable<RawNode> rawNodes, double fallbackLat, double fallbackLon) {
        List<Double> lats = new ArrayList<>();
        List<Double> lons = new ArrayList<>();
        for (RawNode node : rawNodes) {
            lats.add(node.lat());
            lons.add(node.lon());
        }
        return new Bounds(
                lats.stream().min(Double::compareTo).orElse(fallbackLat - 0.005),
                lats.stream().max(Double::compareTo).orElse(fallbackLat + 0.005),
                lons.stream().min(Double::compareTo).orElse(fallbackLon - 0.005),
                lons.stream().max(Double::compareTo).orElse(fallbackLon + 0.005)
        );
    }

    private String siteId(String name, double lat, double lon) {
        String normalized = name == null ? "site" : name.replaceAll("[^\\p{IsAlphabetic}\\p{IsDigit}\\u4e00-\\u9fa5]+", "-").toLowerCase(Locale.ROOT);
        return normalized + "-" + Math.abs((name + lat + "," + lon).hashCode());
    }

    private String defaultValue(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String modeText(String roadType) {
        return switch (roadType) {
            case "bike" -> "自行车道路";
            case "steps" -> "台阶";
            case "service" -> "内部服务道路";
            default -> "步行道路";
        };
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

    private record InternalSiteData(
            String siteId,
            String name,
            String city,
            double lat,
            double lon,
            String status,
            Map<String, Object> quality,
            Map<String, GraphNode> nodes,
            List<Edge> edges,
            List<Facility> facilities,
            Map<String, GeoPoint> geoPoints
    ) {
    }

    private record RawNode(long id, double lat, double lon) {
    }

    private record Bounds(double minLat, double maxLat, double minLon, double maxLon) {
    }

    private record NodeScore(String nodeId, double score) {
    }

    private record NavigableGraph(
            Map<String, GraphNode> nodes,
            List<Edge> edges,
            List<Facility> facilities,
            Map<String, GeoPoint> geoPoints
    ) {
    }

    private record PathResult(
            List<GraphNode> nodes,
            List<RouteSegment> segments,
            double totalDistance,
            double totalMinutes,
            double walkingDistance,
            double bikeDistance,
            double shuttleDistance
    ) {
    }
}
