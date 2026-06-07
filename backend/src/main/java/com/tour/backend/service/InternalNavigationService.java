package com.tour.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Edge;
import com.tour.backend.model.Facility;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import com.tour.backend.model.InternalRouteRequest;
import com.tour.backend.model.IndoorRouteRequest;
import com.tour.backend.model.InternalSiteResolveRequest;
import com.tour.backend.model.RoutePlanResponse;
import com.tour.backend.model.RouteSegment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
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

    private static final String BUPT_SHAHE_SITE_ID = "bupt-shahe-campus";
    private static final double BUPT_SHAHE_LAT = 40.158009;
    private static final double BUPT_SHAHE_LON = 116.290663;
    private static final Bounds BUPT_SHAHE_BOUNDS = new Bounds(40.1542, 40.1610, 116.2872, 116.2964);
    private static final List<IndoorBuildingOption> INDOOR_BUILDING_OPTIONS = List.of(
            new IndoorBuildingOption("s1-info-building", "S1信息楼"),
            new IndoorBuildingOption("s2-lab-building", "S2实验楼"),
            new IndoorBuildingOption("s3-lab-building", "S3实验楼"),
            new IndoorBuildingOption("s4-research-building", "S4科研楼"),
            new IndoorBuildingOption("a-teaching-building", "A区综合教学楼"),
            new IndoorBuildingOption("b-teaching-building", "B区综合教学楼"),
            new IndoorBuildingOption("c-teaching-building", "C区综合教学楼"),
            new IndoorBuildingOption("network-security-building", "网络空间安全学院楼"),
            new IndoorBuildingOption("ai-college-building", "人工智能学院楼"),
            new IndoorBuildingOption("modern-post-building", "现代邮政学院楼"),
            new IndoorBuildingOption("digital-media-building", "数字媒体学院楼"),
            new IndoorBuildingOption("science-building", "理学院楼"),
            new IndoorBuildingOption("humanities-building", "人文学院楼"),
            new IndoorBuildingOption("international-college-building", "国际学院楼")
    );

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Map<String, InternalSiteData> sites = new LinkedHashMap<>();

    @Value("${app.map.overpass-url:https://overpass-api.de/api/interpreter}")
    private String overpassUrl;

    @Value("${app.internal.graph-radius-meters:900}")
    private int graphRadiusMeters;

    @Value("${app.amap.web-service-key:}")
    private String amapWebServiceKey;

    @Value("${app.amap.base-url:https://restapi.amap.com/v3}")
    private String amapBaseUrl;

    public InternalNavigationService(@Value("${app.map.user-agent}") String userAgent, ObjectMapper objectMapper) {
        this.restClient = RestClient.builder()
                .defaultHeader("User-Agent", userAgent)
                .build();
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> resolve(InternalSiteResolveRequest request) {
        if (isBuptShaheRequest(request)) {
            InternalSiteData site = buildBuptShaheSite();
            sites.put(site.siteId(), site);
            return siteSummary(site);
        }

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
        String resolvedMode = defaultValue(request.mode(), "walking");
        if ("hybrid".equalsIgnoreCase(resolvedMode) && "time".equalsIgnoreCase(defaultValue(request.strategy(), "distance"))) {
            return bestHybridTimeRoute(site, request, targets);
        }
        return routeWithMode(site, request, targets, resolvedMode);
    }

    private RoutePlanResponse routeWithMode(InternalSiteData site, InternalRouteRequest request, List<String> targets, String resolvedMode) {
        List<String> order = buildOptimalVisitOrder(site, request.startNodeId(), targets, request.returnToStart(), request.strategy(), resolvedMode);
        List<GraphNode> path = new ArrayList<>();
        List<RouteSegment> segments = new ArrayList<>();
        double totalDistance = 0;
        double totalMinutes = 0;
        double walkingDistance = 0;
        double bikeDistance = 0;
        double shuttleDistance = 0;

        for (int i = 0; i < order.size() - 1; i++) {
            PathResult result = shortestPath(site, order.get(i), order.get(i + 1), request.strategy(), resolvedMode, request.algorithm());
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

        List<GeoPoint> geoPath = buildInternalRouteGeoPath(site, path, segments);

        return new RoutePlanResponse(
                defaultValue(request.strategy(), "distance") + "/" + resolvedMode,
                defaultValue(request.algorithm(), "astar"),
                totalDistance,
                totalMinutes,
                path,
                segments,
                order,
                buildInstructions(path, segments),
                geoPath,
                walkingDistance,
                bikeDistance,
                shuttleDistance
        );
    }

    private RoutePlanResponse bestHybridTimeRoute(InternalSiteData site, InternalRouteRequest request, List<String> targets) {
        List<RoutePlanResponse> candidates = new ArrayList<>();
        for (String mode : List.of("walking", "bike", "hybrid")) {
            try {
                candidates.add(routeWithMode(site, request, targets, mode));
            } catch (IllegalArgumentException ignored) {
            }
        }
        RoutePlanResponse best = candidates.stream()
                .min(Comparator.comparingDouble(RoutePlanResponse::totalMinutes))
                .orElseThrow(() -> new IllegalArgumentException("当前交通方式下起点、终点或途经点不连通"));
        return new RoutePlanResponse(
                defaultValue(request.strategy(), "time") + "/hybrid",
                best.algorithm(),
                best.totalDistance(),
                best.totalMinutes(),
                best.path(),
                best.segments(),
                best.visitOrder(),
                best.instructions(),
                best.geoPath(),
                best.walkingDistance(),
                best.bikeDistance(),
                best.shuttleDistance()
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

    private boolean isBuptShaheRequest(InternalSiteResolveRequest request) {
        String text = ((request.name() == null ? "" : request.name()) + " " + (request.city() == null ? "" : request.city()))
                .toLowerCase(Locale.ROOT);
        if ("builtin".equalsIgnoreCase(defaultValue(request.source(), ""))) {
            return true;
        }
        boolean nearShaheCampus = Math.abs(request.lat() - BUPT_SHAHE_LAT) < 0.01 && Math.abs(request.lon() - BUPT_SHAHE_LON) < 0.01;
        return text.contains("北京邮电大学")
                || text.contains("北邮")
                || text.contains("沙河校区")
                || text.contains("bupt")
                || nearShaheCampus;
    }

    private InternalSiteData buildBuptShaheSite() {
        return buildBuptShaheSiteFromAmap(fetchBuptShahePois());
    }

    private InternalSiteData buildFallbackBuptShaheSite() {
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, GeoPoint> geoPoints = new LinkedHashMap<>();
        Map<String, Edge> edgeMap = new LinkedHashMap<>();
        List<Facility> facilities = new ArrayList<>();

        addCampusNode(nodes, geoPoints, "G_SOUTH", "沙河校区南门", "gate", 40.15192, 116.28356, 102, 128);
        addCampusNode(nodes, geoPoints, "G_EAST", "沙河校区东门", "gate", 40.15435, 116.28908, 176, 104);
        addCampusNode(nodes, geoPoints, "G_WEST", "沙河校区西门", "gate", 40.15620, 116.27720, 18, 78);
        addCampusNode(nodes, geoPoints, "S_METRO", "沙河高教园地铁站", "station", 40.16096, 116.27618, 8, 26);
        addCampusNode(nodes, geoPoints, "J_MAIN", "校园主轴广场", "square", 40.15410, 116.28375, 104, 98);
        addCampusNode(nodes, geoPoints, "J_CENTER", "校园中心路口", "junction", 40.15605, 116.28350, 100, 72);
        addCampusNode(nodes, geoPoints, "B_TEACH", "公共教学楼", "building", 40.15465, 116.28335, 98, 92);
        addCampusNode(nodes, geoPoints, "B_LIBRARY", "图书馆", "library", 40.15478, 116.28672, 146, 90);
        addCampusNode(nodes, geoPoints, "B_INFO", "信息楼S1", "building", 40.15545, 116.28238, 84, 80);
        addCampusNode(nodes, geoPoints, "B_ACTIVITY", "学生活动中心", "building", 40.15568, 116.28722, 154, 76);
        addCampusNode(nodes, geoPoints, "B_CANTEEN", "学生第一食堂", "canteen", 40.15705, 116.28336, 98, 56);
        addCampusNode(nodes, geoPoints, "B_CANTEEN_S", "风味餐厅", "canteen", 40.15674, 116.28402, 108, 60);
        addCampusNode(nodes, geoPoints, "D_S2", "S2宿舍区", "dormitory", 40.15692, 116.28072, 58, 58);
        addCampusNode(nodes, geoPoints, "D_S3", "S3宿舍区", "dormitory", 40.15728, 116.28658, 144, 52);
        addCampusNode(nodes, geoPoints, "D_S4", "S4宿舍区", "dormitory", 40.15805, 116.28806, 166, 40);
        addCampusNode(nodes, geoPoints, "F_STADIUM", "体育场", "sports", 40.15895, 116.28024, 52, 30);
        addCampusNode(nodes, geoPoints, "F_CLINIC", "校医院", "hospital", 40.15912, 116.28495, 120, 30);
        addCampusNode(nodes, geoPoints, "F_EXPRESS", "快递服务中心", "service", 40.15838, 116.28208, 78, 36);
        addCampusNode(nodes, geoPoints, "F_MARKET", "校园超市", "shop", 40.15670, 116.28142, 70, 60);
        addCampusNode(nodes, geoPoints, "F_COFFEE", "咖啡休息区", "cafe", 40.15540, 116.28625, 138, 78);
        addCampusNode(nodes, geoPoints, "F_TOILET_T", "教学楼卫生间", "toilets", 40.15450, 116.28302, 94, 94);
        addCampusNode(nodes, geoPoints, "F_TOILET_L", "图书馆卫生间", "toilets", 40.15490, 116.28638, 140, 88);
        addCampusNode(nodes, geoPoints, "F_PARKING", "访客停车场", "parking", 40.15255, 116.28418, 112, 120);
        addCampusNode(nodes, geoPoints, "F_ATM", "校园ATM", "atm", 40.15648, 116.28308, 94, 64);

        addCampusEdge(edgeMap, geoPoints, "G_SOUTH", "F_PARKING", "service");
        addCampusEdge(edgeMap, geoPoints, "F_PARKING", "J_MAIN", "walking");
        addCampusEdge(edgeMap, geoPoints, "J_MAIN", "B_TEACH", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_TEACH", "F_TOILET_T", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_TEACH", "B_INFO", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_TEACH", "B_LIBRARY", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_LIBRARY", "F_TOILET_L", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_LIBRARY", "F_COFFEE", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_LIBRARY", "B_ACTIVITY", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_ACTIVITY", "G_EAST", "service");
        addCampusEdge(edgeMap, geoPoints, "B_INFO", "J_CENTER", "walking");
        addCampusEdge(edgeMap, geoPoints, "J_CENTER", "B_CANTEEN", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_CANTEEN", "B_CANTEEN_S", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_CANTEEN", "D_S2", "walking");
        addCampusEdge(edgeMap, geoPoints, "B_CANTEEN", "D_S3", "walking");
        addCampusEdge(edgeMap, geoPoints, "D_S3", "D_S4", "walking");
        addCampusEdge(edgeMap, geoPoints, "D_S2", "F_MARKET", "walking");
        addCampusEdge(edgeMap, geoPoints, "D_S2", "G_WEST", "service");
        addCampusEdge(edgeMap, geoPoints, "G_WEST", "S_METRO", "walking");
        addCampusEdge(edgeMap, geoPoints, "D_S2", "F_STADIUM", "walking");
        addCampusEdge(edgeMap, geoPoints, "F_STADIUM", "F_EXPRESS", "walking");
        addCampusEdge(edgeMap, geoPoints, "F_EXPRESS", "F_CLINIC", "walking");
        addCampusEdge(edgeMap, geoPoints, "F_CLINIC", "D_S4", "walking");
        addCampusEdge(edgeMap, geoPoints, "J_CENTER", "F_ATM", "walking");
        addCampusEdge(edgeMap, geoPoints, "J_MAIN", "J_CENTER", "bike");
        addCampusEdge(edgeMap, geoPoints, "B_LIBRARY", "D_S3", "bike");
        addCampusEdge(edgeMap, geoPoints, "F_STADIUM", "J_CENTER", "bike");

        addCampusFacility(facilities, nodes, "G_SOUTH", "南门访客服务点", "校门");
        addCampusFacility(facilities, nodes, "S_METRO", "沙河高教园地铁站", "交通");
        addCampusFacility(facilities, nodes, "B_TEACH", "公共教学楼", "教学楼");
        addCampusFacility(facilities, nodes, "B_LIBRARY", "图书馆", "学习空间");
        addCampusFacility(facilities, nodes, "B_INFO", "信息楼S1", "教学楼");
        addCampusFacility(facilities, nodes, "B_ACTIVITY", "学生活动中心", "活动中心");
        addCampusFacility(facilities, nodes, "B_CANTEEN", "学生第一食堂", "餐厅");
        addCampusFacility(facilities, nodes, "B_CANTEEN_S", "风味餐厅", "餐厅");
        addCampusFacility(facilities, nodes, "D_S2", "S2宿舍区", "宿舍");
        addCampusFacility(facilities, nodes, "D_S3", "S3宿舍区", "宿舍");
        addCampusFacility(facilities, nodes, "D_S4", "S4宿舍区", "宿舍");
        addCampusFacility(facilities, nodes, "F_STADIUM", "体育场", "运动场");
        addCampusFacility(facilities, nodes, "F_CLINIC", "校医院", "医疗服务");
        addCampusFacility(facilities, nodes, "F_EXPRESS", "快递服务中心", "生活服务");
        addCampusFacility(facilities, nodes, "F_MARKET", "校园超市", "生活服务");
        addCampusFacility(facilities, nodes, "F_COFFEE", "咖啡休息区", "咖啡店");
        addCampusFacility(facilities, nodes, "F_TOILET_T", "教学楼卫生间", "卫生间");
        addCampusFacility(facilities, nodes, "F_TOILET_L", "图书馆卫生间", "卫生间");
        addCampusFacility(facilities, nodes, "F_PARKING", "访客停车场", "停车场");
        addCampusFacility(facilities, nodes, "F_ATM", "校园ATM", "ATM");

        addBuptShaheTestSamples(nodes, geoPoints, facilities, BUPT_SHAHE_BOUNDS);
        edgeMap.clear();
        rebuildCampusTravelEdges(edgeMap, nodes, geoPoints);

        Map<String, Object> quality = new LinkedHashMap<>(quality(nodes, new ArrayList<>(edgeMap.values()), facilities));
        decorateBuptQuality(quality, nodes, facilities, "Campus test samples", "北邮沙河校区内部测试样例；所有测试点均放置在校园范围内，用于满足建筑物和服务设施规模测试");

        return new InternalSiteData(
                BUPT_SHAHE_SITE_ID,
                "北京邮电大学沙河校区",
                "北京",
                BUPT_SHAHE_LAT,
                BUPT_SHAHE_LON,
                "ready",
                quality,
                nodes,
                new ArrayList<>(edgeMap.values()),
                facilities,
                geoPoints
        );
    }

    private InternalSiteData buildBuptShaheSiteFromAmap(List<AmapCampusPoi> pois) {
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Map<String, GeoPoint> geoPoints = new LinkedHashMap<>();
        Map<String, Edge> edgeMap = new LinkedHashMap<>();
        List<Facility> facilities = new ArrayList<>();

        Bounds bounds = boundsForAmapPois(pois);
        int index = 1;
        for (AmapCampusPoi poi : pois) {
            String id = "A" + index++;
            GraphNode node = new GraphNode(id, poi.name(), nodeTypeForCategory(poi.category()), toCoordinate(poi.lat(), poi.lon(), bounds), "1F");
            nodes.put(id, node);
            geoPoints.put(id, new GeoPoint(poi.lat(), poi.lon(), poi.name()));
            facilities.add(new Facility("IF_" + id, poi.name(), poi.category(), id, node.coordinate()));
        }
        addBuptShaheTestSamples(nodes, geoPoints, facilities, bounds);

        rebuildCampusTravelEdges(edgeMap, nodes, geoPoints);

        Map<String, Object> quality = new LinkedHashMap<>(quality(nodes, new ArrayList<>(edgeMap.values()), facilities));
        decorateBuptQuality(quality, nodes, facilities, pois.isEmpty() ? "Campus test samples" : "AMap POI + campus test samples", "高德公开 POI 不足以覆盖全部校内设施；系统叠加了校园内部测试样例，所有测试点均位于北邮沙河校区范围内");

        return new InternalSiteData(
                BUPT_SHAHE_SITE_ID,
                "北京邮电大学沙河校区",
                "北京",
                BUPT_SHAHE_LAT,
                BUPT_SHAHE_LON,
                "ready",
                quality,
                nodes,
                new ArrayList<>(edgeMap.values()),
                facilities,
                geoPoints
        );
    }

    private List<AmapCampusPoi> fetchBuptShahePois() {
        if (amapWebServiceKey == null || amapWebServiceKey.isBlank()) {
            return List.of();
        }
        Map<String, AmapCampusPoi> pois = new LinkedHashMap<>();
        for (String keyword : List.of(
                "北京邮电大学沙河校区",
                "北京邮电大学沙河校区 图书馆",
                "北京邮电大学沙河校区 教学楼",
                "北京邮电大学沙河校区 食堂",
                "北京邮电大学沙河校区 宿舍",
                "北京邮电大学沙河校区 体育场",
                "北京邮电大学沙河校区 校医院",
                "北京邮电大学沙河校区 超市",
                "北京邮电大学沙河校区 咖啡",
                "北京邮电大学沙河校区 快递",
                "北京邮电大学沙河校区 停车场"
        )) {
            fetchAmapPois(keyword).stream()
                    .filter(this::isBuptCampusPoi)
                    .forEach(poi -> pois.putIfAbsent(poi.name() + poi.lon() + "," + poi.lat(), poi));
            pauseBetweenAmapRequests();
        }
        return pois.values().stream()
                .filter(poi -> isInsideBuptShahe(poi.lat(), poi.lon()))
                .limit(40)
                .toList();
    }

    public List<Map<String, Object>> indoorBuildings() {
        IndoorBuildingData template = buildIndoorBuildingTemplate(INDOOR_BUILDING_OPTIONS.get(0));
        return INDOOR_BUILDING_OPTIONS.stream()
                .map(building -> Map.<String, Object>of(
                        "buildingId", building.buildingId(),
                        "name", building.name(),
                        "floorCount", template.floors().size(),
                        "template", true,
                        "description", "模拟教学楼室内结构模板，包含大门、电梯、楼层走廊、教室、办公室与公共设施"
                ))
                .toList();
    }

    public Map<String, Object> indoorMap(String buildingId) {
        IndoorBuildingData building = requireIndoorBuilding(buildingId);
        return Map.of(
                "building", Map.of(
                        "buildingId", building.buildingId(),
                        "name", building.name(),
                        "description", building.description()
                ),
                "floors", building.floors(),
                "nodes", building.nodes().values(),
                "edges", building.edges(),
                "facilities", building.facilities()
        );
    }

    public Map<String, Object> indoorRoute(String buildingId, IndoorRouteRequest request) {
        IndoorBuildingData building = requireIndoorBuilding(buildingId);
        IndoorPathResult result = shortestIndoorPath(building, request.startNodeId(), request.targetNodeId(), defaultValue(request.strategy(), "time"));
        return Map.of(
                "buildingId", building.buildingId(),
                "strategy", defaultValue(request.strategy(), "time"),
                "totalDistance", result.totalDistance(),
                "totalMinutes", result.totalMinutes(),
                "path", result.nodes(),
                "segments", result.segments(),
                "instructions", buildIndoorInstructions(result.nodes(), result.segments())
        );
    }

    private List<AmapCampusPoi> fetchAmapPois(String keyword) {
        try {
            URI uri = UriComponentsBuilder.fromUriString(amapBaseUrl + "/place/text")
                    .queryParam("key", amapWebServiceKey)
                    .queryParam("keywords", keyword)
                    .queryParam("city", "北京")
                    .queryParam("citylimit", "false")
                    .queryParam("extensions", "base")
                    .queryParam("offset", 20)
                    .queryParam("page", 1)
                    .queryParam("output", "JSON")
                    .build()
                    .toUri();
            JsonNode root = restClient.get().uri(uri).accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
            if (root == null || !"1".equals(root.path("status").asText())) {
                return List.of();
            }
            List<AmapCampusPoi> result = new ArrayList<>();
            for (JsonNode poi : root.path("pois")) {
                String[] point = poi.path("location").asText(",").split(",");
                if (point.length != 2) {
                    continue;
                }
                String name = poi.path("name").asText("");
                if (name.isBlank()) {
                    continue;
                }
                double lon = parseDouble(point[0]);
                double lat = parseDouble(point[1]);
                result.add(new AmapCampusPoi(name, categoryForAmapPoi(name, poi.path("type").asText("")), lat, lon));
            }
            return result;
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private IndoorBuildingData requireIndoorBuilding(String buildingId) {
        for (IndoorBuildingOption option : INDOOR_BUILDING_OPTIONS) {
            if (option.buildingId().equals(buildingId)) {
                return buildIndoorBuildingTemplate(option);
            }
        }
        throw new IllegalArgumentException("暂未配置该教学楼室内模板: " + buildingId);
    }

    private IndoorBuildingData buildIndoorBuildingTemplate(IndoorBuildingOption building) {
        Map<String, IndoorNode> nodes = new LinkedHashMap<>();
        List<IndoorEdge> edges = new ArrayList<>();
        List<Map<String, Object>> floors = new ArrayList<>();
        List<Map<String, Object>> facilities = new ArrayList<>();

        for (int floor = 1; floor <= 5; floor++) {
            floors.add(Map.of(
                    "floor", floor,
                    "name", floor + "F",
                    "summary", switch (floor) {
                        case 1 -> "入口大厅、值班室、报告厅、公共服务";
                        case 2 -> "公共教室、研讨室、教师办公室";
                        case 3 -> "计算机实验室、网络实验室、设备间";
                        case 4 -> "学院办公室、会议室、开放工位";
                        default -> "创新实验室、屋顶活动室、资料室";
                    }
            ));
            addIndoorNode(nodes, facilities, floor, "L", "大厅/电梯前厅", "lobby", 80, 58);
            addIndoorNode(nodes, facilities, floor, "E", "电梯", "elevator", 104, 58);
            addIndoorNode(nodes, facilities, floor, "S", "楼梯间", "stairs", 126, 58);
            addIndoorNode(nodes, facilities, floor, "W", "西侧走廊", "corridor", 46, 58);
            addIndoorNode(nodes, facilities, floor, "C", "中部走廊", "corridor", 86, 58);
            addIndoorNode(nodes, facilities, floor, "R", "东侧走廊", "corridor", 146, 58);
            addIndoorNode(nodes, facilities, floor, "T", "卫生间", "toilet", 146, 26);
            addIndoorNode(nodes, facilities, floor, "D", "饮水点", "water", 86, 26);
            addIndoorRoom(nodes, facilities, floor, "01", roomName(floor, 1), 34, 22);
            addIndoorRoom(nodes, facilities, floor, "02", roomName(floor, 2), 62, 22);
            addIndoorRoom(nodes, facilities, floor, "03", roomName(floor, 3), 112, 22);
            addIndoorRoom(nodes, facilities, floor, "04", roomName(floor, 4), 158, 22);
            addIndoorRoom(nodes, facilities, floor, "05", roomName(floor, 5), 34, 94);
            addIndoorRoom(nodes, facilities, floor, "06", roomName(floor, 6), 68, 94);
            addIndoorRoom(nodes, facilities, floor, "07", roomName(floor, 7), 116, 94);
            addIndoorRoom(nodes, facilities, floor, "08", roomName(floor, 8), 158, 94);

            connectIndoor(edges, floorId(floor, "L"), floorId(floor, "E"), "lobby", 8);
            connectIndoor(edges, floorId(floor, "E"), floorId(floor, "S"), "lobby", 8);
            connectIndoor(edges, floorId(floor, "W"), floorId(floor, "C"), "corridor", 14);
            connectIndoor(edges, floorId(floor, "C"), floorId(floor, "R"), "corridor", 18);
            connectIndoor(edges, floorId(floor, "L"), floorId(floor, "C"), "corridor", 7);
            connectIndoor(edges, floorId(floor, "C"), floorId(floor, "D"), "corridor", 8);
            connectIndoor(edges, floorId(floor, "R"), floorId(floor, "T"), "corridor", 9);
            connectIndoor(edges, floorId(floor, "W"), floorId(floor, "01"), "corridor", 7);
            connectIndoor(edges, floorId(floor, "W"), floorId(floor, "02"), "corridor", 8);
            connectIndoor(edges, floorId(floor, "C"), floorId(floor, "03"), "corridor", 8);
            connectIndoor(edges, floorId(floor, "R"), floorId(floor, "04"), "corridor", 7);
            connectIndoor(edges, floorId(floor, "W"), floorId(floor, "05"), "corridor", 8);
            connectIndoor(edges, floorId(floor, "C"), floorId(floor, "06"), "corridor", 8);
            connectIndoor(edges, floorId(floor, "C"), floorId(floor, "07"), "corridor", 9);
            connectIndoor(edges, floorId(floor, "R"), floorId(floor, "08"), "corridor", 8);
        }

        addIndoorNode(nodes, facilities, 1, "G", "教学楼大门", "entrance", 80, 112);
        connectIndoor(edges, floorId(1, "G"), floorId(1, "L"), "entrance", 12);
        for (int floor = 1; floor < 5; floor++) {
            connectIndoor(edges, floorId(floor, "E"), floorId(floor + 1, "E"), "elevator", 18);
            connectIndoor(edges, floorId(floor, "S"), floorId(floor + 1, "S"), "stairs", 24);
        }

        return new IndoorBuildingData(
                building.buildingId(),
                building.name(),
                "模拟一栋教学楼室内导航模板：支持大门到电梯、楼层间电梯、楼层内到房间",
                floors,
                nodes,
                edges,
                facilities
        );
    }

    private String roomName(int floor, int index) {
        return switch (floor) {
            case 1 -> List.of("值班室", "报告厅", "公共服务中心", "消防控制室", "门厅休息区", "展示厅", "物业办公室", "无障碍卫生间").get(index - 1);
            case 2 -> List.of("201公共教室", "202公共教室", "203研讨室", "204教师办公室", "205自习室", "206课程答疑室", "207小会议室", "208打印室").get(index - 1);
            case 3 -> List.of("301计算机实验室", "302网络实验室", "303通信实验室", "304设备间", "305开放实验室", "306服务器机房", "307准备室", "308助教办公室").get(index - 1);
            case 4 -> List.of("401学院办公室", "402行政办公室", "403大会议室", "404档案室", "405开放工位", "406导师办公室", "407讨论间", "408资料室").get(index - 1);
            default -> List.of("501创新实验室", "502竞赛训练室", "503项目工作室", "504屋顶活动室", "505创客空间", "506路演室", "507储物间", "508休息室").get(index - 1);
        };
    }

    private String floorId(int floor, String suffix) {
        return "F" + floor + "_" + suffix;
    }

    private void addIndoorRoom(Map<String, IndoorNode> nodes, List<Map<String, Object>> facilities, int floor, String suffix, String name, double x, double y) {
        addIndoorNode(nodes, facilities, floor, suffix, name, "room", x, y);
    }

    private void addIndoorNode(Map<String, IndoorNode> nodes, List<Map<String, Object>> facilities, int floor, String suffix, String name, String type, double x, double y) {
        String id = floorId(floor, suffix);
        IndoorNode node = new IndoorNode(id, name, floor, type, x, y);
        nodes.put(id, node);
        if (!"corridor".equals(type)) {
            facilities.add(Map.of("id", id, "name", name, "floor", floor, "type", type));
        }
    }

    private void connectIndoor(List<IndoorEdge> edges, String from, String to, String type, double distance) {
        double speed = switch (type) {
            case "elevator" -> 90.0;
            case "stairs" -> 30.0;
            default -> 72.0;
        };
        edges.add(new IndoorEdge(from, to, distance, type, speed));
        edges.add(new IndoorEdge(to, from, distance, type, speed));
    }

    private IndoorPathResult shortestIndoorPath(IndoorBuildingData building, String start, String end, String strategy) {
        Map<String, Double> cost = new HashMap<>();
        Map<String, String> parent = new HashMap<>();
        Map<String, IndoorEdge> parentEdge = new HashMap<>();
        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::score));
        cost.put(start, 0.0);
        queue.offer(new NodeScore(start, 0));
        Map<String, List<IndoorEdge>> adjacency = indoorAdjacency(building.edges());
        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (current.score() > cost.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            if (current.nodeId().equals(end)) {
                break;
            }
            for (IndoorEdge edge : adjacency.getOrDefault(current.nodeId(), List.of())) {
                double next = cost.get(current.nodeId()) + indoorWeight(edge, strategy);
                if (next < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), next);
                    parent.put(edge.to(), current.nodeId());
                    parentEdge.put(edge.to(), edge);
                    queue.offer(new NodeScore(edge.to(), next));
                }
            }
        }
        if (!cost.containsKey(end)) {
            throw new IllegalArgumentException("室内起终点不连通");
        }
        List<String> ids = new ArrayList<>();
        String current = end;
        while (current != null) {
            ids.add(current);
            current = parent.get(current);
        }
        java.util.Collections.reverse(ids);
        List<IndoorNode> path = ids.stream().map(building.nodes()::get).toList();
        List<IndoorEdge> segments = new ArrayList<>();
        double distance = 0;
        double minutes = 0;
        for (int i = 1; i < ids.size(); i++) {
            IndoorEdge edge = parentEdge.get(ids.get(i));
            if (edge != null) {
                segments.add(edge);
                distance += edge.distance();
                minutes += indoorMinutes(edge);
            }
        }
        return new IndoorPathResult(path, segments, distance, minutes);
    }

    private Map<String, List<IndoorEdge>> indoorAdjacency(List<IndoorEdge> edges) {
        Map<String, List<IndoorEdge>> adjacency = new HashMap<>();
        for (IndoorEdge edge : edges) {
            adjacency.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge);
        }
        return adjacency;
    }

    private double indoorWeight(IndoorEdge edge, String strategy) {
        return "distance".equalsIgnoreCase(strategy) ? edge.distance() : indoorMinutes(edge);
    }

    private double indoorMinutes(IndoorEdge edge) {
        return edge.distance() / Math.max(edge.speedMetersPerMinute(), 0.1);
    }

    private List<String> buildIndoorInstructions(List<IndoorNode> nodes, List<IndoorEdge> segments) {
        if (nodes.isEmpty()) {
            return List.of();
        }
        List<String> instructions = new ArrayList<>();
        instructions.add("从 " + nodes.get(0).name() + " 出发");
        for (int i = 0; i < segments.size(); i++) {
            IndoorEdge edge = segments.get(i);
            IndoorNode target = nodes.get(i + 1);
            if ("elevator".equals(edge.type())) {
                instructions.add("乘电梯到 " + target.floor() + "F，抵达 " + target.name());
            } else if ("stairs".equals(edge.type())) {
                instructions.add("走楼梯到 " + target.floor() + "F，抵达 " + target.name());
            } else {
                instructions.add("沿室内通道前进 " + Math.round(edge.distance()) + " 米，到达 " + target.name());
            }
        }
        instructions.add("已到达 " + nodes.get(nodes.size() - 1).name());
        return instructions;
    }

    private boolean isBuptCampusPoi(AmapCampusPoi poi) {
        String name = poi.name();
        return name.contains("北京邮电大学")
                || name.contains("北邮")
                || name.contains("沙河校区");
    }

    private boolean isInsideBuptShahe(double lat, double lon) {
        return lat >= BUPT_SHAHE_BOUNDS.minLat()
                && lat <= BUPT_SHAHE_BOUNDS.maxLat()
                && lon >= BUPT_SHAHE_BOUNDS.minLon()
                && lon <= BUPT_SHAHE_BOUNDS.maxLon();
    }

    private void addBuptShaheTestSamples(Map<String, GraphNode> nodes, Map<String, GeoPoint> geoPoints, List<Facility> facilities, Bounds bounds) {
        for (CampusSample sample : buptShaheSamples()) {
            if (nodes.containsKey(sample.id())) {
                continue;
            }
            GraphNode node = new GraphNode(sample.id(), sample.name(), sample.type(), toCoordinate(sample.lat(), sample.lon(), bounds), "1F");
            nodes.put(sample.id(), node);
            geoPoints.put(sample.id(), new GeoPoint(sample.lat(), sample.lon(), sample.name()));
            facilities.add(new Facility("IF_" + sample.id(), sample.name(), sample.category(), sample.id(), node.coordinate()));
        }
    }

    private List<CampusSample> buptShaheSamples() {
        return List.of(
                new CampusSample("TB01", "A区综合教学楼", "building", "建筑物", 40.15505, 116.28915),
                new CampusSample("TB02", "B区综合教学楼", "building", "建筑物", 40.15524, 116.29040),
                new CampusSample("TB03", "C区综合教学楼", "building", "建筑物", 40.15543, 116.29165),
                new CampusSample("TB04", "S1信息楼", "building", "建筑物", 40.15608, 116.28935),
                new CampusSample("TB05", "S2实验楼", "building", "建筑物", 40.15630, 116.29062),
                new CampusSample("TB06", "S3实验楼", "building", "建筑物", 40.15653, 116.29188),
                new CampusSample("TB07", "S4科研楼", "building", "建筑物", 40.15676, 116.29315),
                new CampusSample("TB08", "网络空间安全学院楼", "building", "建筑物", 40.15718, 116.28952),
                new CampusSample("TB09", "人工智能学院楼", "building", "建筑物", 40.15740, 116.29082),
                new CampusSample("TB10", "现代邮政学院楼", "building", "建筑物", 40.15762, 116.29210),
                new CampusSample("TB11", "数字媒体学院楼", "building", "建筑物", 40.15784, 116.29336),
                new CampusSample("TB12", "理学院楼", "building", "建筑物", 40.15822, 116.28964),
                new CampusSample("TB13", "马克思主义学院楼", "building", "建筑物", 40.15843, 116.29092),
                new CampusSample("TB14", "人文学院楼", "building", "建筑物", 40.15865, 116.29220),
                new CampusSample("TB15", "国际学院楼", "building", "建筑物", 40.15887, 116.29348),
                new CampusSample("TB16", "工程训练中心", "building", "建筑物", 40.15922, 116.28978),
                new CampusSample("TB17", "创新创业中心", "building", "建筑物", 40.15943, 116.29105),
                new CampusSample("TB18", "校史展厅", "building", "建筑物", 40.15964, 116.29232),
                new CampusSample("TB19", "行政服务楼", "building", "建筑物", 40.15986, 116.29360),
                new CampusSample("TB20", "图书馆主楼", "library", "建筑物", 40.15955, 116.29147),
                new CampusSample("TB21", "学生公寓雁北园1号楼", "dormitory", "建筑物", 40.16018, 116.28942),
                new CampusSample("TB22", "学生公寓雁北园2号楼", "dormitory", "建筑物", 40.16038, 116.29070),
                new CampusSample("TB23", "学生公寓雁北园3号楼", "dormitory", "建筑物", 40.16058, 116.29198),
                new CampusSample("TB24", "体育馆", "sports", "建筑物", 40.16008, 116.29384),
                new CampusSample("TS01", "南门服务台", "service", "服务设施", 40.15455, 116.29000),
                new CampusSample("TS02", "东门服务台", "service", "服务设施", 40.15615, 116.29605),
                new CampusSample("TS03", "西门服务台", "service", "服务设施", 40.15610, 116.28745),
                new CampusSample("TS04", "教学区饮水点1", "service", "服务设施", 40.15514, 116.28972),
                new CampusSample("TS05", "教学区饮水点2", "service", "服务设施", 40.15533, 116.29105),
                new CampusSample("TS06", "教学区饮水点3", "service", "服务设施", 40.15552, 116.29238),
                new CampusSample("TS07", "教学区卫生间1", "toilets", "服务设施", 40.15508, 116.29008),
                new CampusSample("TS08", "教学区卫生间2", "toilets", "服务设施", 40.15548, 116.29172),
                new CampusSample("TS09", "S楼卫生间1", "toilets", "服务设施", 40.15615, 116.28982),
                new CampusSample("TS10", "S楼卫生间2", "toilets", "服务设施", 40.15660, 116.29255),
                new CampusSample("TS11", "图书馆卫生间", "toilets", "服务设施", 40.15945, 116.29118),
                new CampusSample("TS12", "图书馆自习预约机", "service", "服务设施", 40.15966, 116.29178),
                new CampusSample("TS13", "图书馆打印点", "service", "服务设施", 40.15934, 116.29182),
                new CampusSample("TS14", "校园一卡通充值点", "service", "服务设施", 40.15702, 116.29120),
                new CampusSample("TS15", "校园ATM", "atm", "服务设施", 40.15718, 116.29068),
                new CampusSample("TS16", "快递服务中心", "service", "服务设施", 40.16022, 116.29272),
                new CampusSample("TS17", "菜鸟驿站东区点", "service", "服务设施", 40.15992, 116.29318),
                new CampusSample("TS18", "宿舍区快递柜1", "service", "服务设施", 40.16032, 116.28992),
                new CampusSample("TS19", "宿舍区快递柜2", "service", "服务设施", 40.16064, 116.29134),
                new CampusSample("TS20", "学生第一食堂", "canteen", "服务设施", 40.15882, 116.28942),
                new CampusSample("TS21", "学生第二食堂", "canteen", "服务设施", 40.15896, 116.29052),
                new CampusSample("TS22", "风味餐厅", "canteen", "服务设施", 40.15910, 116.29164),
                new CampusSample("TS23", "清真餐厅", "canteen", "服务设施", 40.15925, 116.29274),
                new CampusSample("TS24", "咖啡休息区", "cafe", "服务设施", 40.15716, 116.29280),
                new CampusSample("TS25", "图书馆咖啡角", "cafe", "服务设施", 40.15970, 116.29120),
                new CampusSample("TS26", "校园超市", "shop", "服务设施", 40.15958, 116.28986),
                new CampusSample("TS27", "生活便利店", "shop", "服务设施", 40.16012, 116.29028),
                new CampusSample("TS28", "文具店", "shop", "服务设施", 40.15768, 116.28996),
                new CampusSample("TS29", "医务室", "hospital", "服务设施", 40.15908, 116.29328),
                new CampusSample("TS30", "心理咨询室", "hospital", "服务设施", 40.15872, 116.29302),
                new CampusSample("TS31", "操场入口", "sports", "服务设施", 40.16030, 116.29352),
                new CampusSample("TS32", "篮球场", "sports", "服务设施", 40.16048, 116.29410),
                new CampusSample("TS33", "网球场", "sports", "服务设施", 40.16068, 116.29472),
                new CampusSample("TS34", "体育器材借还点", "sports", "服务设施", 40.16000, 116.29436),
                new CampusSample("TS35", "访客停车场", "parking", "服务设施", 40.15472, 116.29082),
                new CampusSample("TS36", "东区停车场", "parking", "服务设施", 40.15636, 116.29562),
                new CampusSample("TS37", "自行车停车点1", "parking", "服务设施", 40.15584, 116.28892),
                new CampusSample("TS38", "自行车停车点2", "parking", "服务设施", 40.15732, 116.29418),
                new CampusSample("TS39", "电动车充电点1", "service", "服务设施", 40.15996, 116.28948),
                new CampusSample("TS40", "电动车充电点2", "service", "服务设施", 40.16042, 116.29254),
                new CampusSample("TS41", "校园巴士候车点", "station", "服务设施", 40.15774, 116.29138),
                new CampusSample("TS42", "校内公告栏1", "service", "服务设施", 40.15602, 116.29112),
                new CampusSample("TS43", "校内公告栏2", "service", "服务设施", 40.15818, 116.29278),
                new CampusSample("TS44", "失物招领处", "service", "服务设施", 40.15752, 116.29018),
                new CampusSample("TS45", "保卫处值班点", "service", "服务设施", 40.15492, 116.29142),
                new CampusSample("TS46", "校园维修报修点", "service", "服务设施", 40.15844, 116.28934),
                new CampusSample("TS47", "垃圾分类投放点1", "service", "服务设施", 40.15572, 116.29286),
                new CampusSample("TS48", "垃圾分类投放点2", "service", "服务设施", 40.15972, 116.29066),
                new CampusSample("TS49", "洗衣房1", "service", "服务设施", 40.16026, 116.29008),
                new CampusSample("TS50", "洗衣房2", "service", "服务设施", 40.16058, 116.29148),
                new CampusSample("TS51", "浴室入口", "service", "服务设施", 40.16072, 116.29210),
                new CampusSample("TS52", "开水房1", "service", "服务设施", 40.16012, 116.29092),
                new CampusSample("TS53", "开水房2", "service", "服务设施", 40.16050, 116.29234),
                new CampusSample("TS54", "自动售货机1", "shop", "服务设施", 40.15688, 116.29002),
                new CampusSample("TS55", "自动售货机2", "shop", "服务设施", 40.15802, 116.29318)
        );
    }

    private void rebuildCampusTravelEdges(Map<String, Edge> edgeMap, Map<String, GraphNode> nodes, Map<String, GeoPoint> geoPoints) {
        rebuildWalkingStationEdges(edgeMap, nodes, geoPoints, 4);
        rebuildBikeTrunkEdges(edgeMap, geoPoints);
    }

    private void rebuildWalkingStationEdges(Map<String, Edge> edgeMap, Map<String, GraphNode> nodes, Map<String, GeoPoint> geoPoints, int nearestCount) {
        List<String> nodeIds = new ArrayList<>(nodes.keySet());
        for (String nodeId : nodeIds) {
            GeoPoint point = geoPoints.get(nodeId);
            if (point == null) {
                continue;
            }
            nodeIds.stream()
                    .filter(otherId -> !otherId.equals(nodeId))
                    .filter(otherId -> geoPoints.containsKey(otherId))
                    .sorted(Comparator.comparingDouble(otherId -> {
                        GeoPoint other = geoPoints.get(otherId);
                        return distanceMeters(point.lat(), point.lon(), other.lat(), other.lon());
                    }))
                    .limit(nearestCount)
                    .forEach(otherId -> {
                        GeoPoint other = geoPoints.get(otherId);
                        double distance = distanceMeters(point.lat(), point.lon(), other.lat(), other.lon());
                        addEdge(edgeMap, nodeId, otherId, distance, "walking");
                    });
        }
    }

    private void rebuildBikeTrunkEdges(Map<String, Edge> edgeMap, Map<String, GeoPoint> geoPoints) {
        for (List<String> trunk : buptShaheBikeTrunks()) {
            for (int i = 0; i < trunk.size() - 1; i++) {
                String fromId = trunk.get(i);
                String toId = trunk.get(i + 1);
                GeoPoint from = geoPoints.get(fromId);
                GeoPoint to = geoPoints.get(toId);
                if (from == null || to == null) {
                    continue;
                }
                addEdge(edgeMap, fromId, toId, distanceMeters(from.lat(), from.lon(), to.lat(), to.lon()), "bike");
            }
        }
    }

    private List<List<String>> buptShaheBikeTrunks() {
        return List.of(
                List.of("TS03", "TS37", "TB04", "TS41", "TB07", "TS38", "TS02"),
                List.of("TS01", "TS35", "TB02", "TS14", "TB20", "TS16", "TB24"),
                List.of("TB01", "TB05", "TB09", "TB13", "TB17", "TB22"),
                List.of("TB03", "TB06", "TB10", "TB14", "TB18", "TB23"),
                List.of("TS20", "TS21", "TS22", "TS23", "TS29", "TS36"),
                List.of("TS26", "TS27", "TS39", "TS40", "TS51", "TS53")
        );
    }

    private void decorateBuptQuality(Map<String, Object> quality, Map<String, GraphNode> nodes, List<Facility> facilities, String source, String sourceDetail) {
        long buildingCount = nodes.values().stream()
                .filter(node -> Set.of("building", "library", "dormitory", "sports").contains(node.type()))
                .count();
        long serviceFacilityCount = facilities.stream()
                .filter(facility -> "服务设施".equals(facility.category()) || !"建筑物".equals(facility.category()))
                .count();
        quality.put("source", source);
        quality.put("sourceDetail", sourceDetail);
        quality.put("buildingCount", buildingCount);
        quality.put("serviceFacilityCount", serviceFacilityCount);
    }

    private void pauseBetweenAmapRequests() {
        try {
            Thread.sleep(120);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private List<GeoPoint> buildInternalRouteGeoPath(InternalSiteData site, List<GraphNode> path, List<RouteSegment> segments) {
        if (segments.isEmpty()) {
            return path.stream()
                    .map(node -> site.geoPoints().get(node.id()))
                    .filter(point -> point != null)
                    .toList();
        }
        List<GeoPoint> geoPath = new ArrayList<>();
        for (RouteSegment segment : segments) {
            GeoPoint from = site.geoPoints().get(segment.from());
            GeoPoint to = site.geoPoints().get(segment.to());
            if (from == null || to == null) {
                continue;
            }
            appendGeoPoint(geoPath, from);
            appendGeoPoint(geoPath, to);
        }
        return geoPath;
    }

    private void appendGeoPoint(List<GeoPoint> geoPath, GeoPoint point) {
        if (geoPath.isEmpty()) {
            geoPath.add(point);
            return;
        }
        GeoPoint last = geoPath.get(geoPath.size() - 1);
        if (Math.abs(last.lat() - point.lat()) > 1e-8 || Math.abs(last.lon() - point.lon()) > 1e-8) {
            geoPath.add(point);
        }
    }

    private void addCampusNode(Map<String, GraphNode> nodes,
                               Map<String, GeoPoint> geoPoints,
                               String id,
                               String name,
                               String type,
                               double lat,
                               double lon,
                               double x,
                               double y) {
        GraphNode node = new GraphNode(id, name, type, new Coordinate(x, y), "1F");
        nodes.put(id, node);
        geoPoints.put(id, new GeoPoint(lat, lon, name));
    }

    private void addCampusEdge(Map<String, Edge> edgeMap, Map<String, GeoPoint> geoPoints, String from, String to, String roadType) {
        GeoPoint a = geoPoints.get(from);
        GeoPoint b = geoPoints.get(to);
        if (a == null || b == null) {
            return;
        }
        addEdge(edgeMap, from, to, distanceMeters(a.lat(), a.lon(), b.lat(), b.lon()), roadType);
    }

    private void addCampusFacility(List<Facility> facilities, Map<String, GraphNode> nodes, String nodeId, String name, String category) {
        GraphNode node = nodes.get(nodeId);
        if (node != null) {
            facilities.add(new Facility("IF_" + nodeId, name, category, nodeId, node.coordinate()));
        }
    }

    private Bounds boundsForAmapPois(List<AmapCampusPoi> pois) {
        return new Bounds(
                Math.min(BUPT_SHAHE_BOUNDS.minLat(), pois.stream().map(AmapCampusPoi::lat).min(Double::compareTo).orElse(BUPT_SHAHE_BOUNDS.minLat())),
                Math.max(BUPT_SHAHE_BOUNDS.maxLat(), pois.stream().map(AmapCampusPoi::lat).max(Double::compareTo).orElse(BUPT_SHAHE_BOUNDS.maxLat())),
                Math.min(BUPT_SHAHE_BOUNDS.minLon(), pois.stream().map(AmapCampusPoi::lon).min(Double::compareTo).orElse(BUPT_SHAHE_BOUNDS.minLon())),
                Math.max(BUPT_SHAHE_BOUNDS.maxLon(), pois.stream().map(AmapCampusPoi::lon).max(Double::compareTo).orElse(BUPT_SHAHE_BOUNDS.maxLon()))
        );
    }

    private String categoryForAmapPoi(String name, String type) {
        String text = name + " " + type;
        if (text.contains("地铁") || text.contains("公交") || text.contains("车站")) return "交通";
        if (text.contains("门")) return "校门";
        if (text.contains("图书")) return "学习空间";
        if (text.contains("教学") || text.contains("学院") || text.contains("楼")) return "教学楼";
        if (text.contains("食堂") || text.contains("餐厅") || text.contains("美食") || text.contains("餐饮")) return "餐厅";
        if (text.contains("宿舍") || text.contains("公寓")) return "宿舍";
        if (text.contains("体育") || text.contains("操场")) return "运动场";
        if (text.contains("医院") || text.contains("医疗") || text.contains("卫生")) return "医疗服务";
        if (text.contains("超市") || text.contains("便利")) return "生活服务";
        if (text.contains("咖啡")) return "咖啡店";
        if (text.contains("停车")) return "停车场";
        if (text.contains("快递")) return "生活服务";
        return "校内设施";
    }

    private String nodeTypeForCategory(String category) {
        return switch (category) {
            case "校门" -> "gate";
            case "交通" -> "station";
            case "学习空间" -> "library";
            case "教学楼" -> "building";
            case "餐厅" -> "canteen";
            case "宿舍" -> "dormitory";
            case "运动场" -> "sports";
            case "医疗服务" -> "hospital";
            case "咖啡店" -> "cafe";
            case "生活服务" -> "shop";
            default -> "facility";
        };
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void addEdge(Map<String, Edge> edgeMap, String from, String to, double distance, String roadType) {
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        double speed = idealSpeedForRoad(roadType);
        double forwardCongestion = congestionForEdge(from, to, roadType);
        double backwardCongestion = congestionForEdge(to, from, roadType);
        Edge forward = new Edge(from, to, distance, forwardCongestion, speed, roadType, true);
        Edge backward = new Edge(to, from, distance, backwardCongestion, speed, roadType, true);
        edgeMap.putIfAbsent(from + "->" + to + ":" + roadType, forward);
        edgeMap.putIfAbsent(to + "->" + from + ":" + roadType, backward);
    }

    private double idealSpeedForRoad(String roadType) {
        return switch (defaultValue(roadType, "walking")) {
            case "bike" -> 13.0;
            case "steps" -> 2.8;
            case "service" -> 5.2;
            default -> 4.8;
        };
    }

    private double congestionForEdge(String from, String to, String roadType) {
        int bucket = Math.floorMod((from + "->" + to + ":" + roadType).hashCode(), 7);
        double base = switch (defaultValue(roadType, "walking")) {
            case "bike" -> 0.72;
            case "service" -> 0.68;
            case "steps" -> 0.60;
            default -> 0.64;
        };
        return Math.max(0.35, Math.min(1.0, base + bucket * 0.045));
    }

    private List<String> buildOptimalVisitOrder(InternalSiteData site, String start, List<String> targets, boolean returnToStart, String strategy, String mode) {
        List<String> uniqueTargets = targets.stream()
                .filter(target -> !target.equals(start))
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new))
                .stream()
                .toList();
        if (uniqueTargets.isEmpty()) {
            return returnToStart ? List.of(start, start) : List.of(start);
        }
        if (uniqueTargets.size() > 8) {
            return buildGreedyVisitOrder(site, start, uniqueTargets, returnToStart, strategy, mode);
        }

        VisitSearch best = new VisitSearch(Double.MAX_VALUE, List.of());
        best = searchVisitOrders(site, start, uniqueTargets, returnToStart, strategy, mode, new ArrayList<>(), 0, best);
        if (best.order().isEmpty()) {
            throw new IllegalArgumentException("当前交通方式下起点、终点或途经点不连通");
        }
        List<String> order = new ArrayList<>();
        order.add(start);
        order.addAll(best.order());
        if (returnToStart) {
            order.add(start);
        }
        return order;
    }

    private VisitSearch searchVisitOrders(InternalSiteData site,
                                          String start,
                                          List<String> remaining,
                                          boolean returnToStart,
                                          String strategy,
                                          String mode,
                                          List<String> chosen,
                                          double currentCost,
                                          VisitSearch best) {
        if (currentCost >= best.cost()) {
            return best;
        }
        String current = chosen.isEmpty() ? start : chosen.get(chosen.size() - 1);
        if (remaining.isEmpty()) {
            double totalCost = currentCost + (returnToStart ? routeCost(site, current, start, strategy, mode) : 0);
            return totalCost < best.cost() ? new VisitSearch(totalCost, new ArrayList<>(chosen)) : best;
        }

        for (String next : new ArrayList<>(remaining)) {
            double legCost = routeCost(site, current, next, strategy, mode);
            if (legCost >= Double.MAX_VALUE / 8) {
                continue;
            }
            List<String> nextRemaining = new ArrayList<>(remaining);
            nextRemaining.remove(next);
            List<String> nextChosen = new ArrayList<>(chosen);
            nextChosen.add(next);
            best = searchVisitOrders(site, start, nextRemaining, returnToStart, strategy, mode, nextChosen, currentCost + legCost, best);
        }
        return best;
    }

    private List<String> buildGreedyVisitOrder(InternalSiteData site, String start, List<String> targets, boolean returnToStart, String strategy, String mode) {
        List<String> remaining = new ArrayList<>(targets);
        List<String> order = new ArrayList<>();
        order.add(start);
        String current = start;
        while (!remaining.isEmpty()) {
            String anchor = current;
            String next = remaining.stream()
                    .min(Comparator.comparingDouble(target -> routeCost(site, anchor, target, strategy, mode)))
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

    private double routeCost(InternalSiteData site, String from, String to, String strategy, String mode) {
        return dijkstra(site, from, strategy, mode).getOrDefault(to, Double.MAX_VALUE / 4);
    }

    private PathResult shortestPath(InternalSiteData site, String start, String end, String strategy, String mode, String algorithm) {
        Map<String, Double> cost = new HashMap<>();
        Map<String, String> parent = new HashMap<>();
        Map<String, Edge> parentEdge = new HashMap<>();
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
                double next = cost.get(current.nodeId()) + edgeWeight(edge, strategy, mode);
                if (next < cost.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    cost.put(edge.to(), next);
                    parent.put(edge.to(), current.nodeId());
                    parentEdge.put(edge.to(), edge);
                    double priority = next + ("astar".equalsIgnoreCase(resolvedAlgorithm) ? heuristic(site, edge.to(), end, strategy, mode) : 0);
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
        List<Edge> selectedEdges = new ArrayList<>();
        for (int i = 1; i < ids.size(); i++) {
            Edge edge = parentEdge.get(ids.get(i));
            if (edge != null) {
                selectedEdges.add(edge);
            }
        }
        List<GraphNode> nodes = ids.stream().map(site.nodes()::get).toList();
        List<RouteSegment> segments = new ArrayList<>();
        double distance = 0;
        double minutes = 0;
        double walking = 0;
        double bike = 0;
        double shuttle = 0;
        for (Edge edge : selectedEdges) {
            double edgeMinutes = estimatedMinutes(edge, mode);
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
                double next = cost.get(current.nodeId()) + edgeWeight(edge, strategy, mode);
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

    private boolean edgeAllowed(Edge edge, String mode) {
        String resolvedMode = defaultValue(mode, "walking").toLowerCase(Locale.ROOT);
        String roadType = edge.roadType() == null ? "walking" : edge.roadType().toLowerCase(Locale.ROOT);
        return switch (resolvedMode) {
            case "bike" -> "bike".equals(roadType);
            case "hybrid" -> Set.of("walking", "bike").contains(roadType);
            default -> "walking".equals(roadType);
        };
    }

    private double edgeWeight(Edge edge, String strategy, String mode) {
        if ("time".equalsIgnoreCase(defaultValue(strategy, "distance"))) {
            return estimatedMinutes(edge, mode);
        }
        return edge.distance();
    }

    private double estimatedMinutes(Edge edge, String mode) {
        double realSpeed = Math.max(0.1, edge.idealSpeed() * Math.max(0.01, Math.min(edge.congestion(), 1.0)));
        double metersPerMinute = realSpeed * 1000 / 60;
        return edge.distance() / metersPerMinute;
    }

    private double heuristic(InternalSiteData site, String from, String to, String strategy, String mode) {
        GeoPoint a = site.geoPoints().get(from);
        GeoPoint b = site.geoPoints().get(to);
        if (a == null || b == null) {
            return 0;
        }
        double distance = distanceMeters(a.lat(), a.lon(), b.lat(), b.lon());
        if (!"time".equalsIgnoreCase(defaultValue(strategy, "distance"))) {
            return distance;
        }
        double maxSpeed = switch (defaultValue(mode, "walking").toLowerCase(Locale.ROOT)) {
            case "bike", "hybrid" -> 13.0;
            default -> 5.2;
        };
        return distance / (maxSpeed * 1000 / 60);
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

    private record AmapCampusPoi(String name, String category, double lat, double lon) {
    }

    private record CampusSample(String id, String name, String type, String category, double lat, double lon) {
    }

    private record NodeScore(String nodeId, double score) {
    }

    private record VisitSearch(double cost, List<String> order) {
    }

    private record IndoorBuildingData(
            String buildingId,
            String name,
            String description,
            List<Map<String, Object>> floors,
            Map<String, IndoorNode> nodes,
            List<IndoorEdge> edges,
            List<Map<String, Object>> facilities
    ) {
    }

    private record IndoorBuildingOption(String buildingId, String name) {
    }

    private record IndoorNode(String id, String name, int floor, String type, double x, double y) {
    }

    private record IndoorEdge(String from, String to, double distance, String type, double speedMetersPerMinute) {
    }

    private record IndoorPathResult(
            List<IndoorNode> nodes,
            List<IndoorEdge> segments,
            double totalDistance,
            double totalMinutes
    ) {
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
