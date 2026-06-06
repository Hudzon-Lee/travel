package com.tour.backend.service;

import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Edge;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import com.tour.backend.model.RouteDemoCase;
import com.tour.backend.model.RoutePlanRequest;
import com.tour.backend.model.RoutePlanResponse;
import com.tour.backend.model.RouteSegment;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RouteService {

    private final DataStore dataStore;
    private final OsrmRouteService osrmRouteService;

    public RouteService(DataStore dataStore, OsrmRouteService osrmRouteService) {
        this.dataStore = dataStore;
        this.osrmRouteService = osrmRouteService;
    }

    public RoutePlanResponse plan(RoutePlanRequest request) {
        List<String> visitOrder = buildVisitOrder(request.startId(), request.endId(), request.viaIds(), Boolean.TRUE.equals(request.returnToStart()));
        List<GraphNode> wholePath = new ArrayList<>();
        List<RouteSegment> segments = new ArrayList<>();
        double totalDistance = 0;
        double totalMinutes = 0;
        double walkingDistance = 0;
        double bikeDistance = 0;
        double shuttleDistance = 0;

        for (int i = 0; i < visitOrder.size() - 1; i++) {
            PathResult pathResult = shortestPath(visitOrder.get(i), visitOrder.get(i + 1), request.strategy(), request.mode(), request.algorithm());
            if (i == 0) {
                wholePath.addAll(pathResult.nodes());
            } else {
                wholePath.addAll(pathResult.nodes().subList(1, pathResult.nodes().size()));
            }
            segments.addAll(pathResult.segments());
            totalDistance += pathResult.totalDistance();
            totalMinutes += pathResult.totalMinutes();
            walkingDistance += pathResult.walkingDistance();
            bikeDistance += pathResult.bikeDistance();
            shuttleDistance += pathResult.shuttleDistance();
        }

        return new RoutePlanResponse(
                defaultValue(request.strategy(), "distance") + "/" + defaultValue(request.mode(), "walking"),
                defaultValue(request.algorithm(), "dijkstra"),
                totalDistance,
                totalMinutes,
                wholePath,
                segments,
                visitOrder,
                buildInstructions(wholePath, segments),
                buildGeoPath(wholePath, visitOrder),
                walkingDistance,
                bikeDistance,
                shuttleDistance
        );
    }

    public Map<String, Object> indoorNavigation(String gateId, String roomId) {
        String elevatorHall = preferredNodeId("公共教学楼", "图书馆", "二维码广场");
        List<String> via = List.of(elevatorHall);
        return Map.of(
                "steps", List.of("大门", "电梯厅", "目标房间"),
                "route", plan(new RoutePlanRequest(gateId, roomId, "time", "hybrid", "astar", via, false))
        );
    }

    public List<RouteDemoCase> demoCases() {
        String southGate = preferredNodeId("北京邮电大学沙河校区-南门", "南门", "小南门", "西门");
        String library = preferredNodeId("图书馆", "图书馆自习室", "图书馆东配楼");
        String teachingBuilding = preferredNodeId("公共教学楼", "理学院楼");
        String canteen = preferredNodeId("北京邮电大学沙河校区南区食堂", "风味食堂", "食堂", "教工食堂");
        String station = preferredNodeId("沙河高教园站", "沙河站", "地铁沙河站");

        return List.of(
                buildDemoCase("demo-1", "南门到图书馆", "从沙河校区校门进入后前往图书馆的访客导航样例", southGate, library, List.of(), "distance", "walking", "astar", false),
                buildDemoCase("demo-2", "教学楼到食堂", "从公共教学楼前往食堂的常见校园通行样例", teachingBuilding, canteen, List.of(), "time", "bike", "dijkstra", false),
                buildDemoCase("demo-3", "沙河校区打卡闭环", "依次经过公共教学楼、图书馆和食堂，再返回入口的演示样例", southGate, canteen, List.of(teachingBuilding, library), "time", "hybrid", "astar", true)
        );
    }

    public List<Map<String, Object>> nearbyFacilities(String startNodeId, String category, String keyword, int limit) {
        Map<String, Double> distances = dijkstra(startNodeId, "distance");
        return dataStore.facilities().stream()
                .filter(facility -> category == null || category.isBlank() || facility.category().equalsIgnoreCase(category))
                .filter(facility -> keyword == null || keyword.isBlank() || facility.name().contains(keyword))
                .sorted(Comparator.comparingDouble(facility -> distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE)))
                .limit(limit)
                .map(facility -> Map.<String, Object>of(
                        "facility", facility,
                        "distance", distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE)
                ))
                .toList();
    }

    public List<Map<String, Object>> nearbyFacilitiesFromLocation(double lat, double lon, String category, String keyword, int limit) {
        GraphNode nearestNode = nearestNavigableNode(lat, lon);
        Map<String, Double> distances = dijkstra(nearestNode.id(), "distance", "walking");
        return dataStore.facilities().stream()
                .filter(facility -> category == null || category.isBlank() || facility.category().equalsIgnoreCase(category))
                .filter(facility -> keyword == null || keyword.isBlank() || facility.name().contains(keyword))
                .sorted(Comparator.comparingDouble(facility -> distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE)))
                .limit(limit)
                .map(facility -> {
                    GeoPoint facilityPoint = dataStore.geoPointForNode(facility.nearNodeId());
                    return Map.<String, Object>of(
                            "facility", facility,
                            "distance", distances.getOrDefault(facility.nearNodeId(), Double.MAX_VALUE),
                            "distanceType", "network",
                            "mappedNodeId", nearestNode.id(),
                            "facilityPoint", facilityPoint
                    );
                })
                .toList();
    }

    public Map<String, Object> currentLocationContext(double lat, double lon, String category, String keyword, int limit) {
        GraphNode nearestNode = nearestNavigableNode(lat, lon);

        GeoPoint mappedPoint = dataStore.geoPointForNode(nearestNode.id());
        return Map.of(
                "lat", lat,
                "lon", lon,
                "mappedNodeId", nearestNode.id(),
                "mappedNodeName", nearestNode.name(),
                "mappedDistance", distanceToNode(lat, lon, nearestNode.id()),
                "nearby", nearbyFacilitiesFromLocation(lat, lon, category, keyword, limit),
                "mappedPoint", mappedPoint
        );
    }

    private List<String> buildVisitOrder(String startId, String endId, List<String> viaIds, boolean returnToStart) {
        if (viaIds == null || viaIds.isEmpty()) {
            return returnToStart ? List.of(startId, endId, startId) : List.of(startId, endId);
        }

        List<String> remaining = new ArrayList<>(viaIds);
        List<String> order = new ArrayList<>();
        order.add(startId);
        String current = startId;
        while (!remaining.isEmpty()) {
            String anchor = current;
            String next = remaining.stream()
                    .min(Comparator.comparingDouble(node -> graphDistance(anchor, node, "distance")))
                    .orElseThrow();
            order.add(next);
            remaining.remove(next);
            current = next;
        }
        order.add(endId);
        if (returnToStart) {
            order.add(startId);
        }
        return optimizeVisitOrder(order);
    }

    private List<String> optimizeVisitOrder(List<String> order) {
        if (order.size() <= 3) {
            return order;
        }
        List<String> best = new ArrayList<>(order);
        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 1; i < best.size() - 2; i++) {
                for (int j = i + 1; j < best.size() - 1; j++) {
                    List<String> candidate = new ArrayList<>(best);
                    Collections.reverse(candidate.subList(i, j + 1));
                    if (routeChainCost(candidate) + 1e-6 < routeChainCost(best)) {
                        best = candidate;
                        improved = true;
                    }
                }
            }
        }
        return best;
    }

    private double routeChainCost(List<String> order) {
        double total = 0;
        for (int i = 0; i < order.size() - 1; i++) {
            total += graphDistance(order.get(i), order.get(i + 1), "distance");
        }
        return total;
    }

    private PathResult shortestPath(String startId, String endId, String strategy, String mode, String algorithm) {
        String resolvedStrategy = defaultValue(strategy, "distance");
        String resolvedMode = defaultValue(mode, "walking");
        String resolvedAlgorithm = defaultValue(algorithm, "dijkstra");
        Map<String, Double> cost = new HashMap<>();
        Map<String, String> parent = new HashMap<>();
        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::score));
        cost.put(startId, 0.0);
        queue.offer(new NodeScore(startId, 0));

        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (!"astar".equalsIgnoreCase(resolvedAlgorithm) && current.score() > cost.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            if (current.nodeId().equals(endId)) {
                break;
            }
            for (Edge edge : dataStore.adjacency().getOrDefault(current.nodeId(), List.of())) {
                if (!edgeAllowed(edge, resolvedMode)) {
                    continue;
                }
                double edgeCost = edgeWeight(edge, resolvedStrategy);
                double newCost = cost.get(current.nodeId()) + edgeCost;
                if (newCost < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), newCost);
                    parent.put(edge.to(), current.nodeId());
                    double priority = newCost;
                    if ("astar".equalsIgnoreCase(resolvedAlgorithm)) {
                        priority += heuristic(edge.to(), endId);
                    }
                    queue.offer(new NodeScore(edge.to(), priority));
                }
            }
        }

        if (!startId.equals(endId) && !cost.containsKey(endId)) {
            return directFallbackPath(startId, endId);
        }

        List<String> pathIds = new ArrayList<>();
        String current = endId;
        while (current != null) {
            pathIds.add(current);
            current = parent.get(current);
        }
        Collections.reverse(pathIds);

        List<GraphNode> nodes = pathIds.stream().map(id -> dataStore.graphNodes().get(id)).toList();
        List<RouteSegment> segments = new ArrayList<>();
        double totalDistance = 0;
        double totalMinutes = 0;
        double walkingDistance = 0;
        double bikeDistance = 0;
        double shuttleDistance = 0;
        for (int i = 0; i < pathIds.size() - 1; i++) {
            Edge edge = findEdge(pathIds.get(i), pathIds.get(i + 1));
            double minutes = edge.distance() / Math.max(edge.idealSpeed(), 0.1) * edge.congestion();
            segments.add(new RouteSegment(edge.from(), edge.to(), edge.distance(), minutes, edge.roadType()));
            totalDistance += edge.distance();
            totalMinutes += minutes;
            switch (edge.roadType()) {
                case "bike" -> bikeDistance += edge.distance();
                case "shuttle" -> shuttleDistance += edge.distance();
                default -> walkingDistance += edge.distance();
            }
        }

        return new PathResult(nodes, segments, totalDistance, totalMinutes, walkingDistance, bikeDistance, shuttleDistance);
    }

    private Map<String, Double> dijkstra(String startId, String strategy) {
        return dijkstra(startId, strategy, "walking");
    }

    private Map<String, Double> dijkstra(String startId, String strategy, String mode) {
        Map<String, Double> cost = new HashMap<>();
        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::score));
        cost.put(startId, 0.0);
        queue.offer(new NodeScore(startId, 0));
        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (current.score() > cost.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            for (Edge edge : dataStore.adjacency().getOrDefault(current.nodeId(), List.of())) {
                if (!edgeAllowed(edge, mode)) {
                    continue;
                }
                double newCost = cost.get(current.nodeId()) + edgeWeight(edge, strategy);
                if (newCost < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), newCost);
                    queue.offer(new NodeScore(edge.to(), newCost));
                }
            }
        }
        return cost;
    }

    private double graphDistance(String startId, String endId, String strategy) {
        double graphCost = dijkstra(startId, strategy).getOrDefault(endId, Double.MAX_VALUE / 4);
        if (graphCost >= Double.MAX_VALUE / 8) {
            return directNodeDistance(startId, endId);
        }
        return graphCost;
    }

    private boolean edgeAllowed(Edge edge, String mode) {
        String resolvedMode = defaultValue(mode, "walking").toLowerCase(Locale.ROOT);
        String roadType = edge.roadType() == null ? "walking" : edge.roadType().toLowerCase(Locale.ROOT);
        return switch (resolvedMode) {
            case "bike" -> Set.of("bike", "walking", "sightseeing").contains(roadType);
            case "shuttle" -> Set.of("shuttle", "walking").contains(roadType);
            case "hybrid" -> true;
            default -> Set.of("walking", "sightseeing", "steps").contains(roadType);
        };
    }

    private Edge findEdge(String from, String to) {
        return dataStore.adjacency().getOrDefault(from, List.of()).stream()
                .filter(edge -> edge.to().equals(to))
                .findFirst()
                .orElseThrow();
    }

    private double edgeWeight(Edge edge, String strategy) {
        if ("time".equalsIgnoreCase(strategy)) {
            return edge.distance() / Math.max(edge.idealSpeed(), 0.1) * edge.congestion();
        }
        if ("hybrid".equalsIgnoreCase(strategy)) {
            return edge.distance() * 0.6 + edge.distance() / Math.max(edge.idealSpeed(), 0.1) * edge.congestion() * 0.4;
        }
        return edge.distance();
    }

    private GraphNode nearestNavigableNode(double lat, double lon) {
        return dataStore.graphNodes().values().stream()
                .min(Comparator.comparingDouble(node -> distanceToNode(lat, lon, node.id())))
                .orElseGet(() -> dataStore.graphNodes().values().stream().findFirst().orElseThrow());
    }

    private double heuristic(String fromId, String toId) {
        Coordinate from = dataStore.graphNodes().get(fromId).coordinate();
        Coordinate to = dataStore.graphNodes().get(toId).coordinate();
        return Math.hypot(from.x() - to.x(), from.y() - to.y());
    }

    private String defaultValue(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private List<String> buildInstructions(List<GraphNode> nodes, List<RouteSegment> segments) {
        if (nodes.isEmpty()) {
            return List.of();
        }
        List<String> instructions = new ArrayList<>();
        instructions.add("从" + nodes.get(0).name() + "出发");
        double accumulatedDistance = 0;
        String currentMode = null;
        for (int i = 0; i < segments.size(); i++) {
            RouteSegment segment = segments.get(i);
            GraphNode target = nodes.get(i + 1);
            String mode = instructionMode(segment.roadType());
            accumulatedDistance += segment.distance();
            boolean emit = shouldEmitInstruction(target, mode, currentMode, i, segments.size());
            currentMode = mode;
            if (emit) {
                instructions.add(mode + " " + String.format(Locale.US, "%.0f", accumulatedDistance) + " 米，到达 " + target.name());
                accumulatedDistance = 0;
                currentMode = null;
            }
        }
        instructions.add("已到达目的地 " + nodes.get(nodes.size() - 1).name());
        return instructions;
    }

    private List<GeoPoint> buildGeoPath(List<GraphNode> nodes, List<String> visitOrder) {
        List<GeoPoint> waypointPath = visitOrder.stream()
                .map(dataStore::geoPointForNode)
                .toList();
        Optional<List<GeoPoint>> routedGeometry = osrmRouteService.routeGeometry(waypointPath);
        if (routedGeometry.isPresent()) {
            return routedGeometry.get();
        }
        return nodes.stream()
                .map(node -> {
                    GeoPoint point = dataStore.geoPointForNode(node.id());
                    return new GeoPoint(point.lat(), point.lon(), node.name());
                })
                .toList();
    }

    private RouteDemoCase buildDemoCase(String id, String title, String description, String startId, String endId, List<String> viaIds, String strategy, String mode, String algorithm, boolean returnToStart) {
        RoutePlanResponse preview = plan(new RoutePlanRequest(startId, endId, strategy, mode, algorithm, viaIds, returnToStart));
        return new RouteDemoCase(id, title, description, startId, endId, viaIds, strategy, algorithm, preview);
    }

    private String preferredNodeId(String... candidates) {
        return dataStore.resolveNodeId(candidates)
                .orElseGet(() -> dataStore.graphNodes().keySet().stream().findFirst().orElseThrow());
    }

    private PathResult directFallbackPath(String startId, String endId) {
        GraphNode start = dataStore.graphNodes().get(startId);
        GraphNode end = dataStore.graphNodes().get(endId);
        double distance = directNodeDistance(startId, endId);
        double minutes = distance / 4.5;
        List<GraphNode> nodes = startId.equals(endId) ? List.of(start) : List.of(start, end);
        List<RouteSegment> segments = startId.equals(endId)
                ? List.of()
                : List.of(new RouteSegment(startId, endId, distance, minutes, "walking"));
        return new PathResult(nodes, segments, distance, minutes, distance, 0, 0);
    }

    private double directNodeDistance(String startId, String endId) {
        GeoPoint start = dataStore.geoPointForNode(startId);
        GeoPoint end = dataStore.geoPointForNode(endId);
        return haversine(start.lat(), start.lon(), end.lat(), end.lon());
    }

    private double distanceToNode(double lat, double lon, String nodeId) {
        GeoPoint point = dataStore.geoPointForNode(nodeId);
        return haversine(lat, lon, point.lat(), point.lon());
    }

    private double haversine(double lat1, double lon1, double lat2, double lon2) {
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

    private String instructionMode(String roadType) {
        return switch (roadType) {
            case "bike" -> "沿自行车道前进";
            case "shuttle" -> "沿校园道路前进";
            case "sightseeing" -> "沿景观步道前进";
            default -> "沿步行道前进";
        };
    }

    private boolean shouldEmitInstruction(GraphNode target, String mode, String currentMode, int segmentIndex, int segmentCount) {
        if (segmentIndex == segmentCount - 1) {
            return true;
        }
        if (currentMode != null && !currentMode.equals(mode)) {
            return true;
        }
        return !"junction".equals(target.type());
    }

    private record NodeScore(String nodeId, double score) {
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
