package com.tour.backend.service;

import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Diary;
import com.tour.backend.model.Edge;
import com.tour.backend.model.Facility;
import com.tour.backend.model.FoodStore;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import com.tour.backend.model.Spot;
import com.tour.backend.model.User;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class DataStore {

    private final OsmCampusGraphService osmCampusGraphService;
    private final SqliteStorageService sqliteStorageService;
    private final List<User> users = new ArrayList<>();
    private final List<Spot> spots = new ArrayList<>();
    private final List<Facility> facilities = new ArrayList<>();
    private final List<FoodStore> foodStores = new ArrayList<>();
    private final List<Diary> diaries = new ArrayList<>();
    private final Map<String, GraphNode> graphNodes = new LinkedHashMap<>();
    private final Map<String, List<Edge>> adjacency = new HashMap<>();
    private final Map<String, Set<String>> invertedDiaryIndex = new HashMap<>();
    private final Map<String, String> namedNodes = new LinkedHashMap<>();
    private final Map<String, Diary> diaryTitleIndex = new HashMap<>();
    private final Map<String, GeoPoint> nodeGeoPoints = new LinkedHashMap<>();
    private TrieNode spotTrie = new TrieNode();
    private static final Pattern TRAILING_NUMBER = Pattern.compile("(\\d+)$");

    public DataStore(OsmCampusGraphService osmCampusGraphService, SqliteStorageService sqliteStorageService) {
        this.osmCampusGraphService = osmCampusGraphService;
        this.sqliteStorageService = sqliteStorageService;
    }

    @PostConstruct
    void init() {
        sqliteStorageService.initializeSchema();
        if (sqliteStorageService.isEmpty()) {
            seedInitialData();
            sqliteStorageService.saveInitialData(
                    users,
                    spots,
                    facilities,
                    foodStores,
                    diaries,
                    new ArrayList<>(graphNodes.values()),
                    allEdges(),
                    nodeGeoPoints
            );
        } else {
            loadFromDatabase();
        }
        refreshFacilitiesWithCampusData();
        refreshFoodStoresWithCampusData();
        ensureCampusNpcContent();
        cleanupDemoDiaries();
        refreshTemplateDiaries();
        rebuildSpotTrie();
        rebuildDiaryIndex();
        rebuildDiaryTitleIndex();
    }

    private void seedInitialData() {
        users.clear();
        spots.clear();
        facilities.clear();
        foodStores.clear();
        diaries.clear();
        graphNodes.clear();
        adjacency.clear();
        namedNodes.clear();
        nodeGeoPoints.clear();

        seedGraph();
        seedUsers();
        seedSpots();
        seedFacilities();
        seedFood();
        seedDiaries();
    }

    private void loadFromDatabase() {
        users.clear();
        users.addAll(sqliteStorageService.loadUsers());

        diaries.clear();
        diaries.addAll(sqliteStorageService.loadDiaries());

        spots.clear();
        spots.addAll(sqliteStorageService.loadSpots());

        facilities.clear();
        facilities.addAll(sqliteStorageService.loadFacilities());

        foodStores.clear();
        foodStores.addAll(sqliteStorageService.loadFoodStores());

        graphNodes.clear();
        graphNodes.putAll(sqliteStorageService.loadGraphNodes());

        adjacency.clear();
        graphNodes.keySet().forEach(nodeId -> adjacency.put(nodeId, new ArrayList<>()));
        sqliteStorageService.loadEdges().forEach(edge ->
                adjacency.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge)
        );

        nodeGeoPoints.clear();
        nodeGeoPoints.putAll(sqliteStorageService.loadGeoPoints());

        namedNodes.clear();
        graphNodes.values().forEach(node -> namedNodes.put(node.name(), node.id()));
    }

    private void seedUsers() {
        String[][] profiles = {
                {"alice", "Alice", "alice@example.com", "管理员", "摄影,建筑,美食"},
                {"bob", "Bob", "bob@example.com", "学生", "徒步,校园,咖啡"},
                {"cindy", "Cindy", "cindy@example.com", "游客", "亲子,自然风光,甜品"},
                {"dylan", "Dylan", "dylan@example.com", "游客", "历史人文,展览,博物馆"},
                {"ella", "Ella", "ella@example.com", "学生", "夜景,打卡,川菜"},
                {"frank", "Frank", "frank@example.com", "游客", "湖景,徒步,摄影"},
                {"grace", "Grace", "grace@example.com", "管理员", "文化,广场,咖啡"},
                {"henry", "Henry", "henry@example.com", "学生", "建筑,校园,面食"},
                {"ivy", "Ivy", "ivy@example.com", "游客", "放松,甜品,拍照"},
                {"jack", "Jack", "jack@example.com", "学生", "活动,广场,湘菜"}
        };

        for (int i = 0; i < profiles.length; i++) {
            String[] profile = profiles[i];
            users.add(new User(
                    "U" + (i + 1),
                    profile[0],
                    "123456",
                    profile[1],
                    profile[2],
                    profile[3],
                    List.of(profile[4].split(",")),
                    "喜欢探索不同路线与玩法的" + profile[3]
            ));
        }
    }

    private void seedGraph() {
        graphNodes.clear();
        adjacency.clear();
        namedNodes.clear();
        nodeGeoPoints.clear();

        Optional<OsmCampusGraphService.CampusGraph> campusGraph = osmCampusGraphService.loadCampusGraph();
        if (campusGraph.isPresent()) {
            loadCampusGraph(campusGraph.get());
            return;
        }

        seedFallbackGridGraph();
    }

    private void loadCampusGraph(OsmCampusGraphService.CampusGraph campusGraph) {
        campusGraph.nodes().forEach(node -> {
            graphNodes.put(node.id(), node);
            adjacency.put(node.id(), new ArrayList<>());
            namedNodes.put(node.name(), node.id());
        });
        campusGraph.edges().forEach(edge ->
                adjacency.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge)
        );
        namedNodes.putAll(campusGraph.namedNodes());
        nodeGeoPoints.putAll(campusGraph.geoPoints());
    }

    private void seedFallbackGridGraph() {
        int rows = 12;
        int cols = 20;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                String id = "N" + row + "_" + col;
                GraphNode node = new GraphNode(
                        id,
                        "节点" + row + "-" + col,
                        (row + col) % 5 == 0 ? "building" : "junction",
                        new Coordinate(col * 8.0 + 8, row * 8.0 + 8),
                        row < 4 ? "1F" : row < 8 ? "2F" : "3F"
                );
                graphNodes.put(id, node);
                adjacency.put(id, new ArrayList<>());
                namedNodes.put(node.name(), node.id());
                nodeGeoPoints.put(id, createGeoPoint(row, col, "节点" + row + "-" + col));
            }
        }

        applyCampusLandmarkNamesAndGeo();

        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                if (col + 1 < cols) {
                    addBidirectionalEdge("N" + row + "_" + col, "N" + row + "_" + (col + 1), 8, roadType(row, col), 1.0 + (col % 4) * 0.08, speed(row, col));
                }
                if (row + 1 < rows) {
                    addBidirectionalEdge("N" + row + "_" + col, "N" + (row + 1) + "_" + col, 8, row % 4 == 0 ? "sightseeing" : "walking", 1.0 + (row % 3) * 0.1, 4.5);
                }
                if (row + 1 < rows && col + 1 < cols && (row + col) % 3 == 0) {
                    addBidirectionalEdge("N" + row + "_" + col, "N" + (row + 1) + "_" + (col + 1), 11.3, "shuttle", 0.9, 10.0);
                }
            }
        }
    }

    private GeoPoint createGeoPoint(int row, int col, String label) {
        double southLat = 40.14710;
        double northLat = 40.16420;
        double westLon = 116.27380;
        double eastLon = 116.29120;
        double lat = northLat - (row / 11.0) * (northLat - southLat);
        double lon = westLon + (col / 19.0) * (eastLon - westLon);
        return new GeoPoint(lat, lon, label);
    }

    private void applyCampusLandmarkNamesAndGeo() {
        Map<String, String> aliases = Map.ofEntries(
                Map.entry("N1_9", "沙河校区南门"),
                Map.entry("N2_3", "北沙河东三路路口"),
                Map.entry("N2_9", "高教园南二街校门口"),
                Map.entry("N2_15", "回昌路路口"),
                Map.entry("N3_6", "二维码广场"),
                Map.entry("N3_10", "公共教学楼"),
                Map.entry("N3_14", "图书馆"),
                Map.entry("N4_8", "信息楼S1"),
                Map.entry("N4_15", "学生活动中心"),
                Map.entry("N5_10", "公共教学楼电梯厅"),
                Map.entry("N6_6", "S2宿舍区"),
                Map.entry("N6_10", "学生第一食堂"),
                Map.entry("N6_14", "S3宿舍区"),
                Map.entry("N7_16", "S4宿舍区"),
                Map.entry("N8_5", "体育场"),
                Map.entry("N8_12", "校医院"),
                Map.entry("N9_2", "沙河高教园地铁站"),
                Map.entry("N10_10", "南丰路口"),
                Map.entry("N11_10", "沙河地铁站")
        );

        Map<String, GeoPoint> geoOverrides = Map.ofEntries(
                Map.entry("N1_9", new GeoPoint(40.15192, 116.28356, "沙河校区南门")),
                Map.entry("N2_3", new GeoPoint(40.15315, 116.27785, "北沙河东三路路口")),
                Map.entry("N2_9", new GeoPoint(40.15322, 116.28342, "高教园南二街校门口")),
                Map.entry("N2_15", new GeoPoint(40.15328, 116.28896, "回昌路路口")),
                Map.entry("N3_6", new GeoPoint(40.15410, 116.28084, "二维码广场")),
                Map.entry("N3_10", new GeoPoint(40.15465, 116.28335, "公共教学楼")),
                Map.entry("N3_14", new GeoPoint(40.15478, 116.28672, "图书馆")),
                Map.entry("N4_8", new GeoPoint(40.15545, 116.28238, "信息楼S1")),
                Map.entry("N4_15", new GeoPoint(40.15568, 116.28722, "学生活动中心")),
                Map.entry("N5_10", new GeoPoint(40.15615, 116.28342, "公共教学楼电梯厅")),
                Map.entry("N6_6", new GeoPoint(40.15692, 116.28072, "S2宿舍区")),
                Map.entry("N6_10", new GeoPoint(40.15705, 116.28336, "学生第一食堂")),
                Map.entry("N6_14", new GeoPoint(40.15728, 116.28658, "S3宿舍区")),
                Map.entry("N7_16", new GeoPoint(40.15805, 116.28806, "S4宿舍区")),
                Map.entry("N8_5", new GeoPoint(40.15895, 116.28024, "体育场")),
                Map.entry("N8_12", new GeoPoint(40.15912, 116.28495, "校医院")),
                Map.entry("N9_2", new GeoPoint(40.16096, 116.27618, "沙河高教园地铁站")),
                Map.entry("N10_10", new GeoPoint(40.14792, 116.28318, "南丰路口")),
                Map.entry("N11_10", new GeoPoint(40.14562, 116.28308, "沙河地铁站"))
        );

        aliases.forEach((nodeId, alias) -> {
            GraphNode current = graphNodes.get(nodeId);
            if (current != null) {
                graphNodes.put(nodeId, new GraphNode(current.id(), alias, current.type(), current.coordinate(), current.floor()));
                namedNodes.put(alias, nodeId);
            }
        });

        geoOverrides.forEach(nodeGeoPoints::put);
    }

    private String roadType(int row, int col) {
        if (row % 5 == 0) {
            return "shuttle";
        }
        if (col % 4 == 0) {
            return "bike";
        }
        return "walking";
    }

    private double speed(int row, int col) {
        return switch (roadType(row, col)) {
            case "shuttle" -> 12.0;
            case "bike" -> 9.0;
            default -> 4.5;
        };
    }

    private void addBidirectionalEdge(String from, String to, double distance, String roadType, double congestion, double speed) {
        adjacency.get(from).add(new Edge(from, to, distance, congestion, speed, roadType, true));
        adjacency.get(to).add(new Edge(to, from, distance, congestion, speed, roadType, true));
    }

    private void seedSpots() {
        String[] categories = {"历史人文", "自然风光", "校园地标", "博物馆", "休闲广场"};
        String[] zones = {"东区", "西区", "南区", "北区"};
        String[][] tagPool = {
                {"古建", "拍照", "文化"},
                {"湖景", "徒步", "放松"},
                {"打卡", "建筑", "校园"},
                {"展览", "科普", "亲子"},
                {"夜景", "广场", "活动"}
        };

        List<String> nodeIds = orderedNodeIds();
        int index = 0;
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 20; col++) {
                String nodeId = nodeIds.get(index % nodeIds.size());
                GraphNode node = graphNodes.get(nodeId);
                int categoryIndex = index % categories.length;
                spots.add(new Spot(
                        "S" + index,
                        categories[categoryIndex] + (index + 1) + "号点",
                        categories[categoryIndex],
                        zones[index % zones.length],
                        List.of(tagPool[categoryIndex]),
                        60 + (index % 40),
                        3.8 + ((index % 12) * 0.1),
                        55 + (index % 35),
                        node.coordinate()
                ));
                index++;
            }
        }
    }

    private void seedFacilities() {
        String[] categories = {"卫生间", "超市", "餐厅", "校医院", "停车场", "咖啡店", "游客中心", "充电站", "ATM", "纪念品店"};
        List<String> nodeIds = orderedNodeIds();
        for (int i = 0; i < 60; i++) {
            String nodeId = nodeIds.get((i * 3) % nodeIds.size());
            Coordinate coordinate = graphNodes.get(nodeId).coordinate();
            facilities.add(new Facility("F" + i, categories[i % categories.length] + (i + 1), categories[i % categories.length], nodeId, coordinate));
        }
    }

    private void seedFood() {
        foodStores.clear();
        foodStores.addAll(buildCampusFoodStores());
    }

    private void seedDiaries() {
        // 真实日记由用户发布或由 ensureRealDestinationDiaries 补齐，不再生成东区/西区等演示日记。
    }

    public List<Spot> spots() {
        return spots;
    }

    public List<User> users() {
        return users;
    }

    public List<Facility> facilities() {
        return facilities;
    }

    public List<FoodStore> foodStores() {
        return foodStores;
    }

    public List<Diary> diaries() {
        return diaries;
    }

    public Map<String, GraphNode> graphNodes() {
        return graphNodes;
    }

    public Map<String, List<Edge>> adjacency() {
        return adjacency;
    }

    public Map<String, Set<String>> invertedDiaryIndex() {
        return invertedDiaryIndex;
    }

    public Map<String, Diary> diaryTitleIndex() {
        return diaryTitleIndex;
    }

    public void rebuildDiaryIndex() {
        invertedDiaryIndex.clear();
        buildDiaryIndex();
    }

    public List<Spot> spotByPrefix(String prefix) {
        TrieNode current = spotTrie;
        for (char ch : prefix.toLowerCase(Locale.ROOT).toCharArray()) {
            current = current.children().get(ch);
            if (current == null) {
                return List.of();
            }
        }
        Set<String> spotIds = current.spotIds();
        return spots.stream().filter(spot -> spotIds.contains(spot.id())).collect(Collectors.toList());
    }

    public Optional<User> findUserByUsername(String username) {
        return users.stream().filter(user -> user.username().equalsIgnoreCase(username)).findFirst();
    }

    public Optional<User> findUserById(String userId) {
        return users.stream().filter(user -> user.id().equals(userId)).findFirst();
    }

    public Map<String, String> namedNodes() {
        return namedNodes;
    }

    public Optional<String> resolveNodeId(String... candidates) {
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            String exact = namedNodes.get(candidate);
            if (exact != null) {
                return Optional.of(exact);
            }
            Optional<String> byName = graphNodes.values().stream()
                    .filter(node -> node.name().equalsIgnoreCase(candidate) || node.name().contains(candidate))
                    .map(GraphNode::id)
                    .findFirst();
            if (byName.isPresent()) {
                return byName;
            }
        }
        return Optional.empty();
    }

    public GeoPoint geoPointForNode(String nodeId) {
        GraphNode node = graphNodes.get(nodeId);
        String label = node == null ? "地点" : node.name();
        return nodeGeoPoints.getOrDefault(nodeId, new GeoPoint(40.15608, 116.28333, label));
    }

    public Map<String, GeoPoint> geoPoints() {
        return nodeGeoPoints;
    }

    public User addUser(User user) {
        users.add(user);
        sqliteStorageService.insertUser(user);
        return user;
    }

    public User updateUser(User updated) {
        for (int i = 0; i < users.size(); i++) {
            if (users.get(i).id().equals(updated.id())) {
                users.set(i, updated);
                sqliteStorageService.updateUser(updated);
                return updated;
            }
        }
        throw new IllegalArgumentException("用户不存在: " + updated.id());
    }

    public Diary addDiary(Diary diary) {
        diaries.add(0, diary);
        sqliteStorageService.insertDiary(diary);
        rebuildDiaryIndex();
        rebuildDiaryTitleIndex();
        return diary;
    }

    public Diary updateDiary(Diary updated) {
        for (int i = 0; i < diaries.size(); i++) {
            if (diaries.get(i).id().equals(updated.id())) {
                diaries.set(i, updated);
                sqliteStorageService.updateDiary(updated);
                rebuildDiaryIndex();
                rebuildDiaryTitleIndex();
                return updated;
            }
        }
        throw new IllegalArgumentException("日记不存在: " + updated.id());
    }

    public boolean deleteDiary(String diaryId) {
        boolean removed = diaries.removeIf(item -> item.id().equals(diaryId));
        if (removed) {
            sqliteStorageService.deleteDiary(diaryId);
            rebuildDiaryIndex();
            rebuildDiaryTitleIndex();
        }
        return removed;
    }

    public Diary incrementDiaryView(String diaryId) {
        for (int i = 0; i < diaries.size(); i++) {
            Diary current = diaries.get(i);
            if (current.id().equals(diaryId)) {
                Diary updated = new Diary(
                        current.id(),
                        current.title(),
                        current.destination(),
                        current.author(),
                        current.content(),
                        current.media(),
                        current.popularity() + 1,
                        current.rating(),
                        current.interests(),
                        current.ratingCount(),
                        current.originalBytes(),
                        current.compressedBytes()
                );
                return updateDiary(updated);
            }
        }
        throw new IllegalArgumentException("日记不存在: " + diaryId);
    }

    public Diary rateDiary(String diaryId, double score) {
        for (int i = 0; i < diaries.size(); i++) {
            Diary current = diaries.get(i);
            if (current.id().equals(diaryId)) {
                int nextCount = Math.max(current.ratingCount(), 1) + 1;
                double nextRating = (current.rating() * Math.max(current.ratingCount(), 1) + score) / nextCount;
                Diary updated = new Diary(
                        current.id(),
                        current.title(),
                        current.destination(),
                        current.author(),
                        current.content(),
                        current.media(),
                        current.popularity(),
                        Math.round(nextRating * 10.0) / 10.0,
                        current.interests(),
                        nextCount,
                        current.originalBytes(),
                        current.compressedBytes()
                );
                return updateDiary(updated);
            }
        }
        throw new IllegalArgumentException("日记不存在: " + diaryId);
    }

    public String nextUserId() {
        return "U" + nextNumericSuffix(users.stream().map(User::id).toList());
    }

    public String nextDiaryId() {
        return "D" + nextNumericSuffix(diaries.stream().map(Diary::id).toList());
    }

    private void refreshFoodStoresWithCampusData() {
        List<FoodStore> curatedFoods = buildCampusFoodStores();
        foodStores.clear();
        foodStores.addAll(curatedFoods);
        sqliteStorageService.replaceFoodStores(curatedFoods);
    }

    private void refreshFacilitiesWithCampusData() {
        List<Facility> curatedFacilities = buildCampusFacilities();
        facilities.clear();
        facilities.addAll(curatedFacilities);
        sqliteStorageService.replaceFacilities(curatedFacilities);
    }

    private List<Facility> buildCampusFacilities() {
        List<Facility> result = new ArrayList<>(List.of(
                buildFacility("CF1", "图书馆", "学习空间", "图书馆"),
                buildFacility("CF2", "公共教学楼", "教学楼", "公共教学楼"),
                buildFacility("CF3", "学生活动中心", "活动中心", "学生活动中心"),
                buildFacility("CF4", "体育场", "运动场", "体育场"),
                buildFacility("CF5", "校医院", "医疗服务", "校医院"),
                buildFacility("CF6", "风味餐厅", "餐厅", "风味食堂", "学生第一食堂"),
                buildFacility("CF7", "教工食堂", "餐厅", "教工食堂", "学生第一食堂"),
                buildFacility("CF8", "学生第一食堂", "餐厅", "学生第一食堂"),
                buildFacility("CF9", "沙河高教园地铁站", "交通", "沙河高教园地铁站", "沙河高教园站"),
                buildFacility("CF10", "信息楼S1", "教学楼", "信息楼S1"),
                buildFacility("CF11", "校园超市", "生活服务", "S2宿舍区", "学生活动中心"),
                buildFacility("CF12", "南门访客服务点", "校门", "北京邮电大学沙河校区-南门", "南门", "小南门")
        ));
        String[] categories = {"卫生间", "超市", "餐厅", "校医院", "停车场", "咖啡店", "游客中心", "充电站", "ATM", "纪念品店", "学习空间", "交通"};
        List<String> nodeIds = orderedNodeIds();
        int index = 0;
        while (result.size() < 60) {
            String category = categories[index % categories.length];
            String nodeId = nodeIds.get((index * 5 + 3) % nodeIds.size());
            GraphNode node = graphNodes.get(nodeId);
            result.add(new Facility(
                    "CFX" + index,
                    category + "服务点" + (index + 1),
                    category,
                    nodeId,
                    node.coordinate()
            ));
            index++;
        }
        return result;
    }

    private Facility buildFacility(String id, String name, String category, String... nodeCandidates) {
        String nodeId = resolveNodeId(nodeCandidates)
                .orElseGet(() -> graphNodes.keySet().stream().findFirst().orElseThrow());
        GraphNode node = graphNodes.get(nodeId);
        return new Facility(id, name, category, nodeId, node.coordinate());
    }

    private void ensureCampusNpcContent() {
        ensureUserExists(
                "testuser",
                "testuser",
                "testuser@example.com",
                "游客",
                List.of("校园", "美食"),
                "新注册用户"
        );
        ensureUserExists(
                "campus_momo",
                "Momo学姐",
                "momo@bupt-tour.local",
                "校园向导",
                List.of("校园漫步", "图书馆", "拍照"),
                "擅长分享北邮沙河校区的步行路线、拍照机位和自习去处。"
        );
        ensureUserExists(
                "food_alan",
                "Alan同学",
                "alan@bupt-tour.local",
                "美食侦察员",
                List.of("美食", "探店", "咖啡"),
                "专门记录北邮周边的高性价比餐厅和适合同学聚餐的地方。"
        );
        ensureUserExists(
                "photo_luna",
                "Luna",
                "luna@bupt-tour.local",
                "摄影爱好者",
                List.of("摄影", "夜景", "建筑"),
                "喜欢在校园里找适合拍照的教学楼、操场和傍晚光线。"
        );
        ensureUserExists(
                "visitor_zhou",
                "周末游客阿周",
                "zhou@bupt-tour.local",
                "访客",
                List.of("校园参观", "路线规划", "轻松散步"),
                "第一次来北邮也能跟着他的日记很快熟悉沙河校区。"
        );

        ensureDiaryExists(new Diary(
                "D_BUPT_1",
                "第一次逛北邮沙河校区，南门进校的轻松路线",
                "北京邮电大学",
                "周末游客阿周",
                "我这次是从沙河校区南门进校，先沿主路往公共教学楼方向走，整体路线很清晰，路上经过的广场和教学区也很好认。中途顺路去图书馆门口拍了几张照片，整体节奏比较轻松，适合第一次来学校参观的朋友。最后从图书馆继续往校园中心散步，基本不用绕路，配合系统里的导航页就能很快找到主要建筑。",
                List.of("/media/bupt-walk-1.jpg"),
                128,
                4.8,
                List.of("校园参观", "路线规划", "图书馆")
        ));
        ensureDiaryExists(new Diary(
                "D_BUPT_2",
                "北邮图书馆和教学楼之间，适合傍晚散步拍照",
                "北京邮电大学",
                "Luna",
                "如果想在北邮沙河校区找一条适合傍晚散步的路线，我很推荐从公共教学楼慢慢走到图书馆附近。这一段视野比较开阔，晚上的光线落在建筑立面上很好看，操场周边也能顺手拍到很有校园感的照片。对喜欢拍照的人来说，这条线不会太累，而且建筑、道路和绿化层次都比较丰富。",
                List.of("/media/bupt-photo-1.jpg", "/media/bupt-photo-2.jpg"),
                116,
                4.7,
                List.of("摄影", "建筑", "夜景")
        ));
        ensureDiaryExists(new Diary(
                "D_BUPT_3",
                "从教学区去周边吃饭，北邮沙河一顿晚饭怎么安排",
                "北京邮电大学",
                "Alan同学",
                "这篇主要记录我从教学区下课以后去周边商圈吃晚饭的路线。先从校内主路步行到靠近地铁和商圈一侧，再根据当天想吃的类型选择西式简餐、火锅或者咖啡轻食。像必胜客、呷哺呷哺和瑞幸这种店都比较稳定，适合同学聚餐或者和朋友边聊边休息。把日记和推荐导航页一起看，会更容易理解从校内到周边商圈的过渡路线。",
                List.of("/media/bupt-food-1.jpg"),
                122,
                4.8,
                List.of("美食", "探店", "路线规划")
        ));
        ensureDiaryExists(new Diary(
                "D_BUPT_4",
                "北邮沙河校区半日打卡：图书馆、操场和校园中心",
                "北京邮电大学",
                "Momo学姐",
                "如果你只有半天时间想快速了解北邮沙河校区，我会推荐一个非常稳妥的打卡顺序：先看图书馆，再去操场附近感受校园氛围，最后回到校园中心区域。这样安排的好处是路线顺，不容易走回头路，而且能把校园里最有代表性的几个空间都看一遍。对于新生家长或者第一次来学校的访客来说，这种路线会比随便逛更省时间。",
                List.of("/media/bupt-tour-1.jpg"),
                135,
                4.9,
                List.of("校园漫步", "打卡", "操场")
        ));
        ensureDiaryExists(new Diary(
                "D_BUPT_5",
                "适合第一次来北邮的导航体验记录",
                "北京邮电大学",
                "周末游客阿周",
                "我这次特意拿着系统里的推荐导航页去走了一遍北邮沙河校区，整体体验比单纯看地图清楚很多。尤其是从南门到图书馆这一段，实际走下来会发现重要节点和页面里的推荐内容是能对应上的。看完地图以后再切到旅游日记广场，也能补上很多更生活化的体验细节，比如哪里适合停下来拍照、哪里适合顺路吃饭。",
                List.of("/media/bupt-guide-1.jpg"),
                109,
                4.6,
                List.of("路线规划", "初次到访", "校园体验")
        ));
        ensureDiaryExists(new Diary(
                "D_CITY_1",
                "故宫博物院一日游：从午门到神武门的慢慢看",
                "故宫博物院",
                "Dylan",
                "这次故宫一日游我没有追求把所有展馆都看完，而是把路线控制在午门、太和殿、中轴线和神武门一带。上午人流相对集中，建议先看主要建筑，再把下午留给东西六宫和文创店。文字记录之外，我还整理了几张建筑细节照片和一段走过红墙夹道的小视频，回看时很容易想起当天的光线和脚步声。",
                List.of("/media/diary-palace-cover.jpg", "/media/diary-palace-wall.jpg", "/media/diary-palace-walk.mp4"),
                168,
                4.9,
                List.of("历史人文", "建筑", "摄影")
        ));
        ensureDiaryExists(new Diary(
                "D_CITY_2",
                "颐和园傍晚散步，昆明湖边的风比照片更温柔",
                "颐和园",
                "Cindy",
                "颐和园很适合傍晚去，尤其是从东宫门进入后慢慢走到昆明湖边。当天我没有安排太紧的路线，只记录了长廊、湖面和远处建筑的变化。日记里放了湖边照片，也保留了一段短视频，用来记录风吹过水面的声音。适合亲子、散步和想放松的人。",
                List.of("/media/diary-summer-palace-cover.jpg", "/media/diary-summer-palace-lake.mp4"),
                143,
                4.7,
                List.of("自然风光", "亲子", "放松")
        ));
        ensureDiaryExists(new Diary(
                "D_CITY_3",
                "清华校园参观：建筑、草坪和校园生活感",
                "清华大学",
                "Henry",
                "清华校园比我想象中更适合慢慢走，教学楼、草坪、校门和路边自行车都很有学校生活感。我把路线重点放在校园建筑和拍照点上，日记里既有文字路线，也有几张建筑照片。对于把学校也当作旅游目的地的人来说，这种校园日记比单纯地图更有参考价值。",
                List.of("/media/diary-tsinghua-cover.jpg", "/media/diary-tsinghua-building.jpg"),
                132,
                4.6,
                List.of("校园", "建筑", "拍照")
        ));
        ensureDiaryExists(new Diary(
                "D_CITY_4",
                "上海外滩夜景记录：适合第一次来上海的人",
                "上海外滩",
                "Ella",
                "外滩夜景非常适合用图文和视频一起记录。文字部分我写了从南京东路走到江边的路线，图片记录了亮灯后的建筑，视频则记录了人群和江风。第一次来上海的话，不建议只打卡拍照，可以留一点时间坐在江边看看对岸灯光变化。",
                List.of("/media/diary-bund-cover.jpg", "/media/diary-bund-night.jpg", "/media/diary-bund-video.mp4"),
                151,
                4.8,
                List.of("夜景", "城市漫步", "摄影")
        ));
    }

    private void ensureUserExists(String username,
                                  String displayName,
                                  String email,
                                  String role,
                                  List<String> interests,
                                  String bio) {
        boolean exists = users.stream().anyMatch(user ->
                user.username().equalsIgnoreCase(username) || user.displayName().equalsIgnoreCase(displayName)
        );
        if (!exists) {
            addUser(new User(
                    nextUserId(),
                    username,
                    "123456",
                    displayName,
                    email,
                    role,
                    interests,
                    bio
            ));
        }
    }

    private void ensureDiaryExists(Diary diary) {
        boolean exists = diaries.stream().anyMatch(item ->
                item.id().equalsIgnoreCase(diary.id()) || item.title().equalsIgnoreCase(diary.title())
        );
        if (!exists) {
            addDiary(diary);
        }
    }

    private void cleanupDemoDiaries() {
        List<String> demoDiaryIds = diaries.stream()
                .filter(this::isDemoDiary)
                .map(Diary::id)
                .toList();
        demoDiaryIds.forEach(this::deleteDiary);
    }

    private boolean isDemoDiary(Diary diary) {
        if (diary.content().contains("适合课程设计演示")) {
            return true;
        }
        return diary.media().stream().anyMatch(item -> item.startsWith("/media/demo-"));
    }

    private void refreshTemplateDiaries() {
        for (Diary diary : new ArrayList<>(diaries)) {
            if (!isTemplateDiary(diary)) {
                continue;
            }
            updateDiary(new Diary(
                    diary.id(),
                    rewriteDiaryTitle(diary),
                    diary.destination(),
                    diary.author(),
                    buildRealisticDiaryContent(diary),
                    diary.media(),
                    diary.popularity(),
                    diary.rating(),
                    rewriteDiaryInterests(diary),
                    diary.ratingCount(),
                    diary.originalBytes(),
                    diary.compressedBytes()
            ));
        }
    }

    private boolean isTemplateDiary(Diary diary) {
        return diary.id().startsWith("D_NATION_")
                || diary.title().contains("旅行记录")
                || diary.content().contains("配套日记沿用项目原有日记模板")
                || diary.content().contains("只补充地点说明和展示图片");
    }

    private String rewriteDiaryTitle(Diary diary) {
        String destination = diary.destination();
        if (destination.contains("大学") || destination.contains("学院")) {
            return destination + "校园漫步：教学楼、草坪和学生生活";
        }
        if (destination.contains("博物馆") || destination.contains("纪念馆") || destination.contains("美术馆")) {
            return destination + "参观日记：展厅、文创和慢慢看的下午";
        }
        if (destination.contains("山") || destination.contains("湖") || destination.contains("森林") || destination.contains("公园")) {
            return destination + "半日游：把脚步放慢的一条路线";
        }
        return destination + "旅行日记：路线、拍照和休息点记录";
    }

    private List<String> rewriteDiaryInterests(Diary diary) {
        String destination = diary.destination();
        if (destination.contains("大学") || destination.contains("学院")) {
            return List.of("校园参观", "建筑", "拍照");
        }
        if (destination.contains("博物馆") || destination.contains("纪念馆") || destination.contains("美术馆")) {
            return List.of("展览", "文化", "亲子");
        }
        if (destination.contains("山") || destination.contains("湖") || destination.contains("森林") || destination.contains("公园")) {
            return List.of("自然风光", "徒步", "摄影");
        }
        return diary.interests().isEmpty() ? List.of("路线规划", "美食", "打卡") : diary.interests();
    }

    private String buildRealisticDiaryContent(Diary diary) {
        String destination = diary.destination();
        String specific = specificDiaryContent(destination);
        if (!specific.isBlank()) {
            return specific;
        }
        if (destination.contains("大学") || destination.contains("学院")) {
            return """
                    这次去 %s，我把路线定成“正门-校名石或主楼-图书馆-中心草坪/湖边-食堂生活区”。先在校门口拍一张能看清学校名字的照片，再沿主路往校园核心区走，这样不容易迷路，也能把学校最有识别度的空间串起来。

                    走到图书馆附近时最适合停下来观察：门口台阶、公告栏、自行车停放区和学生进出的动线，都很能体现这所学校的日常。再往中心草坪或湖边走，画面会从建筑变成开阔空间，适合拍人像和校园风景。中途如果看到食堂或咖啡点，可以进去休息十几分钟，顺手记录价格和排队情况。

                    如果第一次来，建议不要只在校门口打卡。至少走到主楼或图书馆，再折到生活区看一眼，才能知道这所学校不只是一个名字。校园游最有意思的地方，是能把建筑、学生生活和城市气质放在同一条路线上看。
                    """.formatted(destination);
        }
        if (destination.contains("博物馆") || destination.contains("纪念馆") || destination.contains("美术馆")) {
            return """
                    %s 比我预想中更适合慢慢看。进馆后我没有急着把所有展厅刷完，而是先看入口导览，再挑最感兴趣的几个展区细看。这样走下来不会太累，也能记住展品之间的故事。

                    展厅里光线比较稳定，适合记录细节，但热门展柜前会排队，建议先避开人最多的区域。中途我在休息区整理了一下照片和文字，把印象最深的展品、展厅动线和文创店位置都写进了日记。

                    如果是第一次来，建议预留两个半小时以上。别只拍入口和大展品，很多角落里的说明牌、窗边光线和展厅出口的小空间，反而更容易留下旅行记忆。
                    """.formatted(destination);
        }
        if (destination.contains("山") || destination.contains("湖") || destination.contains("森林") || destination.contains("公园")) {
            return """
                    去 %s 的这天，我特意把行程排得很松，只保留一条主路线和几个可以停下来的点。刚开始走的时候风景变化不算强烈，但越往里走，水面、树影和路边的声音会慢慢把节奏降下来。

                    我比较推荐上午或傍晚来，光线柔和，拍照也不容易过曝。路上最好带一瓶水，遇到视野开阔的地方可以多停几分钟，不一定非要把所有小景点都走完。旅行日记里我放了几张沿途照片，也记下了适合休息的位置。

                    这类地方最适合不赶时间的人。与其追求“我来过”，不如把一段路走舒服：哪里有树荫，哪里适合拍照，哪里人少安静，这些细节比路线本身更有用。
                    """.formatted(destination);
        }
        return """
                这次去 %s，我把重点放在路线、拍照点和中途休息体验上。出发前先查了地图，确定入口和核心游览区，到了现场再根据人流调整顺序，这样比完全照攻略走轻松很多。

                前半程主要看代表性景点，后半程留给拍照和找吃的。中途我记录了几个比较实用的小细节：哪里更适合拍全景，哪里人少，哪里可以坐下来休息，附近有没有方便吃饭的地方。这些内容写进日记后，比单纯收藏地点更方便下次回看。

                如果你也准备来这里，建议不要把时间压得太满。留一点空白给临时发现的小店、路边风景和同行人的节奏，旅行体验会自然很多。
                """.formatted(destination);
    }

    private String specificDiaryContent(String destination) {
        if (destination.contains("天津大学")) {
            return """
                    这次去天津大学，我把路线安排成“校门-北洋广场-敬业湖-教学楼群-食堂周边”这一圈。天津大学给我的第一印象不是单纯的“高校打卡”，而是老牌工科大学那种很稳的校园气质：道路宽、楼体厚重，湖边和树荫又把节奏压得很慢。

                    如果去的是卫津路校区，可以把北洋广场、冯骥才文学艺术研究院附近和青年湖一带放在一起走；如果去北洋园校区，则更适合看新校区的大尺度空间、湖面和现代教学楼。春天海棠开的时候很值得专门留时间，花和红砖建筑放在一起拍照效果很好。

                    我建议不要只在校门拍照就走。沿湖走一段，再去教学楼之间看看学生上课下课的动线，最后到食堂或咖啡点休息，会比“到此一游”更像真正逛过天津大学。日记里的照片我主要留给湖边、主楼外立面和树荫下的路。
                    """;
        }
        if (destination.contains("北京大学")) {
            return """
                    北京大学最适合慢慢走的路线，是从西门进入后先看校门和办公楼一带，再往未名湖、博雅塔方向走。未名湖边的视野很好，湖面、塔影和岸边树木几乎构成了北大最经典的画面。

                    我这次没有急着绕完整个校园，而是把时间留给湖边和静园附近。静园草坪周围很有校园生活气息，路过的学生、骑行的人和游客混在一起，但并不显得杂乱。拍照的话，博雅塔不一定要正面拍，湖边斜角度反而更自然。

                    如果第一次来北大，建议提前确认开放和预约要求。进校后尽量少打扰教学秩序，把路线控制在未名湖、博雅塔、静园和主要道路附近，就能体验到很完整的校园氛围。
                    """;
        }
        if (destination.contains("清华大学")) {
            return """
                    清华大学这次我重点走了二校门、清华学堂、大礼堂和近春园一带。它和很多城市景点不一样，最打动人的不是单个建筑，而是建筑、树木、草坪和骑车学生共同形成的校园秩序。

                    二校门附近适合拍第一张封面图，但人会比较多。我更喜欢从大礼堂往草坪方向慢慢走，红砖建筑和开阔空间放在一起，特别有老校园的气质。近春园一带则更安静，适合放慢脚步。

                    如果把清华当作旅游目的地，建议至少留两小时。不要只追热门机位，可以把路线拆成建筑线和自然线：前半段看二校门、大礼堂、清华学堂，后半段去近春园和校内水系附近散步。
                    """;
        }
        if (destination.contains("故宫")) {
            return """
                    这次故宫我没有贪多，而是按午门、太和门、三大殿、东西六宫、神武门的顺序慢慢走。午门进来的一刻空间突然打开，红墙、黄瓦和中轴线会一下子把人拉进历史感里。

                    三大殿适合看建筑尺度，但人也最多。我更喜欢从中轴线稍微往两侧走，去看墙边光影和宫门细节。东西六宫的节奏比三大殿慢一些，适合边看说明牌边拍局部照片，比如门钉、屋檐、琉璃构件和院落之间的窄巷。

                    如果只安排半天，建议别把所有展馆都塞进去。上午走中轴线，下午挑一侧宫区细看，最后从神武门出去看角楼。故宫最值得记录的不是“我走完了多少”，而是某一段红墙下停留时的光线和安静。
                    """;
        }
        if (destination.contains("颐和园")) {
            return """
                    颐和园这次我从东宫门进入，先看仁寿殿，再沿长廊往昆明湖边走。长廊很适合慢慢看，梁枋上的彩画和湖面风景交替出现，不会像纯爬山路线那样累。

                    我最喜欢的是昆明湖边的那段路，尤其傍晚光线落到水面上的时候，远处佛香阁和十七孔桥的轮廓会变得很柔和。游客多的时候不用急着挤桥，可以在湖边找一个角度拍全景。

                    如果第一次来，推荐路线是东宫门-长廊-昆明湖-十七孔桥，体力够再上佛香阁。颐和园适合留出空白时间，边走边停，比按清单打卡更舒服。
                    """;
        }
        if (destination.contains("外滩")) {
            return """
                    上海外滩最好的时间还是傍晚到夜里。我这次从南京东路慢慢走到江边，先看天色变暗，再等陆家嘴灯光一点点亮起来。这个过程比单纯拍一张夜景照更有记忆点。

                    外滩一侧的万国建筑群适合白天看细节，夜里则适合拍整体轮廓；对岸东方明珠、上海中心和环球金融中心组成的天际线，是第一次来上海很难错过的画面。人多的时候不要一直挤在栏杆边，可以往两端走一点，视角反而更干净。

                    我建议把外滩和南京东路步行街放在同一条路线里。前半段解决吃饭和逛街，后半段留给江边夜景。视频比照片更能记录现场的风、人声和灯光变化。
                    """;
        }
        if (destination.contains("张家界")) {
            return """
                    张家界国家森林公园不能用普通城市景点的节奏来逛。我这次把重点放在袁家界、金鞭溪和山上观景台，提前接受“走路多、排队多、天气影响大”这件事，心态会轻松很多。

                    山上最震撼的是石柱群突然从云雾里露出来的瞬间，照片很难完全拍出高度感。金鞭溪则是另一种体验，水声、树荫和峡谷让人从观景台的人群里慢慢退出来。鞋一定要舒服，雨后路面会滑。

                    如果时间有限，不建议硬塞所有区域。可以一天走袁家界和天子山，另一天走金鞭溪。张家界真正值得写进日记的，是天气变化带来的不确定感：同一个观景台，云开和云合完全像两个地方。
                    """;
        }
        if (destination.contains("西湖")) {
            return """
                    西湖这次我没有坐车绕一圈，而是选择从断桥走到白堤，再慢慢往孤山方向去。湖边的节奏很适合散步，走一段停一段，比赶景点舒服得多。

                    断桥人很多，但往白堤深处走会慢慢安静下来。湖面、柳树、远山和游船都很适合拍照，尤其阴天也不难看。孤山附近可以顺路看建筑和小路，累了就找湖边长椅坐一会儿。

                    西湖适合把“路线”写得松一点：断桥-白堤-孤山是一条很稳的初次游览线，如果还有时间再接苏堤或湖滨。它的美不在某一个点，而在你愿意慢下来走完一段路。
                    """;
        }
        return "";
    }

    private List<FoodStore> buildCampusFoodStores() {
        return List.of(
                buildFoodStore("FD1", "必胜客(隆兴购物广场店)", "隆兴购物广场", "西式简餐", List.of("商圈", "聚餐", "披萨"), 90, 4.7, "沙河站", "沙河地铁站"),
                buildFoodStore("FD2", "呷哺呷哺(隆兴购物广场店)", "隆兴购物广场", "火锅", List.of("商圈", "聚餐", "火锅"), 91, 4.6, "沙河站", "沙河地铁站"),
                buildFoodStore("FD3", "达美乐比萨(沙河高教园店)", "沙河高教园商圈", "西式简餐", List.of("外卖热门", "夜宵", "披萨"), 88, 4.5, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD4", "紫光园(沙河高教园店)", "沙河高教园商圈", "北京小吃", List.of("早餐", "清真", "本地口味"), 86, 4.4, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD5", "比格比萨自助(沙河店)", "沙河商圈", "自助餐", List.of("聚会", "自助", "学生优惠"), 84, 4.3, "沙河站", "沙河地铁站"),
                buildFoodStore("FD6", "阿田大虾烧烤餐厅(沙河高教园店)", "沙河高教园商圈", "烧烤", List.of("夜宵", "聚餐", "重口味"), 85, 4.4, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD7", "姐姐家螺蛳粉米线", "南丰路餐饮带", "粉面", List.of("快餐", "酸辣", "学生喜爱"), 80, 4.2, "南丰路口", "南丰路口"),
                buildFoodStore("FD8", "瑞幸咖啡(沙河高教园店)", "沙河高教园商圈", "咖啡简餐", List.of("咖啡", "自习", "外带"), 89, 4.5, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD9", "杨铭宇黄焖鸡米饭(沙河店)", "沙河商圈", "中式快餐", List.of("工作日", "外卖", "性价比"), 83, 4.1, "沙河站", "沙河地铁站"),
                buildFoodStore("FD10", "南城香(沙河高教园店)", "沙河高教园商圈", "中式快餐", List.of("早餐", "简餐", "连锁"), 87, 4.4, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD11", "和合谷(沙河高教园店)", "沙河高教园商圈", "中式快餐", List.of("盖饭", "工作餐", "连锁"), 82, 4.1, "沙河高教园地铁站", "沙河高教园地铁站"),
                buildFoodStore("FD12", "袁记云饺(沙河店)", "沙河商圈", "粉面", List.of("饺子", "快餐", "晚餐"), 78, 4.0, "沙河站", "沙河地铁站")
        );
    }

    private FoodStore buildFoodStore(String id,
                                     String dishName,
                                     String restaurant,
                                     String cuisine,
                                     List<String> tags,
                                     double popularity,
                                     double rating,
                                     String... nodeCandidates) {
        String nodeId = resolveNodeId(nodeCandidates)
                .orElseGet(() -> graphNodes.keySet().stream().findFirst().orElseThrow());
        return new FoodStore(
                id,
                dishName,
                restaurant,
                cuisine,
                tags,
                popularity,
                rating,
                nodeId,
                graphNodes.get(nodeId).coordinate()
        );
    }

    private void rebuildSpotTrie() {
        spotTrie = new TrieNode();
        for (Spot spot : spots) {
            TrieNode current = spotTrie;
            String word = spot.name().toLowerCase(Locale.ROOT);
            for (char ch : word.toCharArray()) {
                current = current.children().computeIfAbsent(ch, key -> new TrieNode());
                current.spotIds().add(spot.id());
            }
        }
    }

    private void buildDiaryIndex() {
        for (Diary diary : diaries) {
            String normalized = (diary.title() + " " + diary.content() + " " + diary.destination()).toLowerCase(Locale.ROOT);
            for (String token : normalized.split("[^\\p{IsAlphabetic}\\p{IsDigit}\\u4e00-\\u9fa5]+")) {
                if (!token.isBlank()) {
                    invertedDiaryIndex.computeIfAbsent(token, key -> new LinkedHashSet<>()).add(diary.id());
                }
            }
        }
    }

    private void rebuildDiaryTitleIndex() {
        diaryTitleIndex.clear();
        for (Diary diary : diaries) {
            diaryTitleIndex.put(diary.title().toLowerCase(Locale.ROOT), diary);
        }
    }

    private List<String> orderedNodeIds() {
        return graphNodes.values().stream()
                .sorted(Comparator.comparingInt((GraphNode node) -> plannerPriority(node.type())).thenComparing(GraphNode::name))
                .map(GraphNode::id)
                .toList();
    }

    private int plannerPriority(String type) {
        return switch (type) {
            case "gate", "station", "building", "canteen", "hospital", "square" -> 0;
            default -> 1;
        };
    }

    private List<Edge> allEdges() {
        return adjacency.values().stream().flatMap(List::stream).toList();
    }

    private int nextNumericSuffix(List<String> ids) {
        return ids.stream()
                .map(TRAILING_NUMBER::matcher)
                .filter(Matcher::find)
                .mapToInt(match -> Integer.parseInt(match.group(1)))
                .max()
                .orElse(0) + 1;
    }
}
