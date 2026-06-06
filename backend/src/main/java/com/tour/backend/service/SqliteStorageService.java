package com.tour.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tour.backend.model.Coordinate;
import com.tour.backend.model.Diary;
import com.tour.backend.model.Edge;
import com.tour.backend.model.Facility;
import com.tour.backend.model.FoodStore;
import com.tour.backend.model.GeoPoint;
import com.tour.backend.model.GraphNode;
import com.tour.backend.model.Spot;
import com.tour.backend.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

@Service
public class SqliteStorageService {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {
    };

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final String datasourceUrl;

    public SqliteStorageService(JdbcTemplate jdbcTemplate,
                                ObjectMapper objectMapper,
                                @Value("${spring.datasource.url}") String datasourceUrl) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.datasourceUrl = datasourceUrl;
    }

    public void initializeSchema() {
        ensureDatabaseDirectory();
        jdbcTemplate.execute("""
                create table if not exists users (
                    id text primary key,
                    username text not null unique,
                    password text not null,
                    display_name text not null,
                    email text not null,
                    role text not null,
                    interests text not null,
                    bio text not null
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists diaries (
                    id text primary key,
                    title text not null,
                    destination text not null,
                    author text not null,
                    content text not null,
                    media text not null,
                    popularity real not null,
                    rating real not null,
                    interests text not null
                )
                """);
        ensureColumn("diaries", "rating_count", "integer not null default 1");
        ensureColumn("diaries", "compressed_content", "text");
        ensureColumn("diaries", "original_bytes", "integer not null default 0");
        ensureColumn("diaries", "compressed_bytes", "integer not null default 0");
        jdbcTemplate.execute("""
                create table if not exists spots (
                    id text primary key,
                    name text not null,
                    category text not null,
                    zone text not null,
                    tags text not null,
                    popularity real not null,
                    rating real not null,
                    interest_score real not null,
                    coord_x real not null,
                    coord_y real not null
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists facilities (
                    id text primary key,
                    name text not null,
                    category text not null,
                    near_node_id text not null,
                    coord_x real not null,
                    coord_y real not null
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists food_stores (
                    id text primary key,
                    name text not null,
                    restaurant text not null,
                    cuisine text not null,
                    tags text not null,
                    popularity real not null,
                    rating real not null,
                    near_node_id text not null,
                    coord_x real not null,
                    coord_y real not null
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists graph_nodes (
                    id text primary key,
                    name text not null,
                    type text not null,
                    coord_x real not null,
                    coord_y real not null,
                    floor text not null
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists graph_edges (
                    from_id text not null,
                    to_id text not null,
                    distance real not null,
                    congestion real not null,
                    ideal_speed real not null,
                    road_type text not null,
                    bidirectional integer not null,
                    primary key (from_id, to_id)
                )
                """);
        jdbcTemplate.execute("""
                create table if not exists geo_points (
                    node_id text primary key,
                    lat real not null,
                    lon real not null,
                    label text not null
                )
                """);
    }

    public boolean isEmpty() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from users", Integer.class);
        return count == null || count == 0;
    }

    @Transactional
    public void saveInitialData(
            List<User> users,
            List<Spot> spots,
            List<Facility> facilities,
            List<FoodStore> foodStores,
            List<Diary> diaries,
            List<GraphNode> graphNodes,
            List<Edge> edges,
            Map<String, GeoPoint> geoPoints
    ) {
        jdbcTemplate.update("delete from users");
        jdbcTemplate.update("delete from diaries");
        jdbcTemplate.update("delete from spots");
        jdbcTemplate.update("delete from facilities");
        jdbcTemplate.update("delete from food_stores");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from geo_points");
        jdbcTemplate.update("delete from graph_nodes");

        users.forEach(this::insertUser);
        diaries.forEach(this::insertDiary);
        spots.forEach(this::insertSpot);
        facilities.forEach(this::insertFacility);
        foodStores.forEach(this::insertFoodStore);
        graphNodes.forEach(this::insertGraphNode);
        edges.forEach(this::insertEdge);
        geoPoints.forEach(this::insertGeoPoint);
    }

    public List<User> loadUsers() {
        return jdbcTemplate.query("""
                select id, username, password, display_name, email, role, interests, bio
                from users
                order by id
                """, (rs, rowNum) -> new User(
                rs.getString("id"),
                rs.getString("username"),
                rs.getString("password"),
                rs.getString("display_name"),
                rs.getString("email"),
                rs.getString("role"),
                readStringList(rs.getString("interests")),
                rs.getString("bio")
        ));
    }

    public List<Diary> loadDiaries() {
        return jdbcTemplate.query("""
                select id, title, destination, author, content, media, popularity, rating, interests,
                       rating_count, compressed_content, original_bytes, compressed_bytes
                from diaries
                order by id desc
                """, (rs, rowNum) -> new Diary(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("destination"),
                rs.getString("author"),
                readCompressedContent(rs.getString("compressed_content"), rs.getString("content")),
                readStringList(rs.getString("media")),
                rs.getDouble("popularity"),
                rs.getDouble("rating"),
                readStringList(rs.getString("interests")),
                rs.getInt("rating_count"),
                rs.getInt("original_bytes"),
                rs.getInt("compressed_bytes")
        ));
    }

    public List<Spot> loadSpots() {
        return jdbcTemplate.query("""
                select id, name, category, zone, tags, popularity, rating, interest_score, coord_x, coord_y
                from spots
                order by id
                """, (rs, rowNum) -> new Spot(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getString("zone"),
                readStringList(rs.getString("tags")),
                rs.getDouble("popularity"),
                rs.getDouble("rating"),
                rs.getDouble("interest_score"),
                new Coordinate(rs.getDouble("coord_x"), rs.getDouble("coord_y"))
        ));
    }

    public List<Facility> loadFacilities() {
        return jdbcTemplate.query("""
                select id, name, category, near_node_id, coord_x, coord_y
                from facilities
                order by id
                """, (rs, rowNum) -> new Facility(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getString("near_node_id"),
                new Coordinate(rs.getDouble("coord_x"), rs.getDouble("coord_y"))
        ));
    }

    public List<FoodStore> loadFoodStores() {
        return jdbcTemplate.query("""
                select id, name, restaurant, cuisine, tags, popularity, rating, near_node_id, coord_x, coord_y
                from food_stores
                order by id
                """, (rs, rowNum) -> new FoodStore(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("restaurant"),
                rs.getString("cuisine"),
                readStringList(rs.getString("tags")),
                rs.getDouble("popularity"),
                rs.getDouble("rating"),
                rs.getString("near_node_id"),
                new Coordinate(rs.getDouble("coord_x"), rs.getDouble("coord_y"))
        ));
    }

    public Map<String, GraphNode> loadGraphNodes() {
        return jdbcTemplate.query("""
                select id, name, type, coord_x, coord_y, floor
                from graph_nodes
                order by id
                """, (rs, rowNum) -> new GraphNode(
                    rs.getString("id"),
                    rs.getString("name"),
                    rs.getString("type"),
                    new Coordinate(rs.getDouble("coord_x"), rs.getDouble("coord_y")),
                    rs.getString("floor")
        )).stream().collect(LinkedHashMap::new, (map, node) -> map.put(node.id(), node), Map::putAll);
    }

    public List<Edge> loadEdges() {
        return jdbcTemplate.query("""
                select from_id, to_id, distance, congestion, ideal_speed, road_type, bidirectional
                from graph_edges
                order by from_id, to_id
                """, (rs, rowNum) -> new Edge(
                rs.getString("from_id"),
                rs.getString("to_id"),
                rs.getDouble("distance"),
                rs.getDouble("congestion"),
                rs.getDouble("ideal_speed"),
                rs.getString("road_type"),
                rs.getInt("bidirectional") == 1
        ));
    }

    public Map<String, GeoPoint> loadGeoPoints() {
        return jdbcTemplate.query("""
                select node_id, lat, lon, label
                from geo_points
                order by node_id
                """, (rs, rowNum) -> Map.entry(
                rs.getString("node_id"),
                new GeoPoint(rs.getDouble("lat"), rs.getDouble("lon"), rs.getString("label"))
        )).stream().collect(LinkedHashMap::new, (map, entry) -> map.put(entry.getKey(), entry.getValue()), Map::putAll);
    }

    public void insertUser(User user) {
        jdbcTemplate.update("""
                insert into users (id, username, password, display_name, email, role, interests, bio)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                user.id(), user.username(), user.password(), user.displayName(), user.email(), user.role(),
                writeStringList(user.interests()), user.bio());
    }

    public void updateUser(User user) {
        jdbcTemplate.update("""
                update users
                set username = ?, password = ?, display_name = ?, email = ?, role = ?, interests = ?, bio = ?
                where id = ?
                """,
                user.username(), user.password(), user.displayName(), user.email(), user.role(),
                writeStringList(user.interests()), user.bio(), user.id());
    }

    public void insertDiary(Diary diary) {
        CompressionResult compression = compress(diary.content());
        jdbcTemplate.update("""
                insert into diaries (id, title, destination, author, content, media, popularity, rating, interests,
                                     rating_count, compressed_content, original_bytes, compressed_bytes)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                diary.id(), diary.title(), diary.destination(), diary.author(), "",
                writeStringList(diary.media()), diary.popularity(), diary.rating(), writeStringList(diary.interests()),
                Math.max(diary.ratingCount(), 1), compression.encoded(), compression.originalBytes(), compression.compressedBytes());
    }

    public void updateDiary(Diary diary) {
        CompressionResult compression = compress(diary.content());
        jdbcTemplate.update("""
                update diaries
                set title = ?, destination = ?, author = ?, content = ?, media = ?, popularity = ?, rating = ?, interests = ?,
                    rating_count = ?, compressed_content = ?, original_bytes = ?, compressed_bytes = ?
                where id = ?
                """,
                diary.title(), diary.destination(), diary.author(), "", writeStringList(diary.media()),
                diary.popularity(), diary.rating(), writeStringList(diary.interests()),
                Math.max(diary.ratingCount(), 1), compression.encoded(), compression.originalBytes(), compression.compressedBytes(), diary.id());
    }

    public void deleteDiary(String diaryId) {
        jdbcTemplate.update("delete from diaries where id = ?", diaryId);
    }

    @Transactional
    public void replaceFoodStores(List<FoodStore> foodStores) {
        jdbcTemplate.update("delete from food_stores");
        foodStores.forEach(this::insertFoodStore);
    }

    @Transactional
    public void replaceFacilities(List<Facility> facilities) {
        jdbcTemplate.update("delete from facilities");
        facilities.forEach(this::insertFacility);
    }

    private void insertSpot(Spot spot) {
        jdbcTemplate.update("""
                insert into spots (id, name, category, zone, tags, popularity, rating, interest_score, coord_x, coord_y)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                spot.id(), spot.name(), spot.category(), spot.zone(), writeStringList(spot.tags()),
                spot.popularity(), spot.rating(), spot.interestScore(), spot.coordinate().x(), spot.coordinate().y());
    }

    private void insertFacility(Facility facility) {
        jdbcTemplate.update("""
                insert into facilities (id, name, category, near_node_id, coord_x, coord_y)
                values (?, ?, ?, ?, ?, ?)
                """,
                facility.id(), facility.name(), facility.category(), facility.nearNodeId(),
                facility.coordinate().x(), facility.coordinate().y());
    }

    private void insertFoodStore(FoodStore foodStore) {
        jdbcTemplate.update("""
                insert into food_stores (id, name, restaurant, cuisine, tags, popularity, rating, near_node_id, coord_x, coord_y)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                foodStore.id(), foodStore.name(), foodStore.restaurant(), foodStore.cuisine(),
                writeStringList(foodStore.tags()), foodStore.popularity(), foodStore.rating(),
                foodStore.nearNodeId(), foodStore.coordinate().x(), foodStore.coordinate().y());
    }

    private void insertGraphNode(GraphNode node) {
        jdbcTemplate.update("""
                insert into graph_nodes (id, name, type, coord_x, coord_y, floor)
                values (?, ?, ?, ?, ?, ?)
                """,
                node.id(), node.name(), node.type(), node.coordinate().x(), node.coordinate().y(), node.floor());
    }

    private void insertEdge(Edge edge) {
        jdbcTemplate.update("""
                insert into graph_edges (from_id, to_id, distance, congestion, ideal_speed, road_type, bidirectional)
                values (?, ?, ?, ?, ?, ?, ?)
                """,
                edge.from(), edge.to(), edge.distance(), edge.congestion(), edge.idealSpeed(), edge.roadType(),
                edge.bidirectional() ? 1 : 0);
    }

    private void insertGeoPoint(String nodeId, GeoPoint point) {
        jdbcTemplate.update("""
                insert into geo_points (node_id, lat, lon, label)
                values (?, ?, ?, ?)
                """,
                nodeId, point.lat(), point.lon(), point.label());
    }

    private String writeStringList(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("列表字段序列化失败", exception);
        }
    }

    private List<String> readStringList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(value, STRING_LIST_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("列表字段反序列化失败", exception);
        }
    }

    private void ensureDatabaseDirectory() {
        if (datasourceUrl == null || !datasourceUrl.startsWith("jdbc:sqlite:")) {
            return;
        }
        String rawPath = datasourceUrl.substring("jdbc:sqlite:".length());
        Path databasePath = Path.of(rawPath).toAbsolutePath().normalize();
        Path parent = databasePath.getParent();
        if (parent == null) {
            return;
        }
        try {
            Files.createDirectories(parent);
        } catch (Exception exception) {
            throw new IllegalStateException("创建 SQLite 数据目录失败: " + parent, exception);
        }
    }

    private void ensureColumn(String tableName, String columnName, String definition) {
        List<String> columns = jdbcTemplate.query("pragma table_info(" + tableName + ")", (rs, rowNum) -> rs.getString("name"));
        if (!columns.contains(columnName)) {
            jdbcTemplate.execute("alter table " + tableName + " add column " + columnName + " " + definition);
        }
    }

    private CompressionResult compress(String content) {
        String value = content == null ? "" : content;
        byte[] original = value.getBytes(StandardCharsets.UTF_8);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(original);
            }
            byte[] compressed = bytes.toByteArray();
            return new CompressionResult(Base64.getEncoder().encodeToString(compressed), original.length, compressed.length);
        } catch (Exception exception) {
            throw new IllegalStateException("日记内容压缩失败", exception);
        }
    }

    private String readCompressedContent(String encoded, String fallback) {
        if (encoded == null || encoded.isBlank()) {
            return fallback == null ? "" : fallback;
        }
        try {
            byte[] compressed = Base64.getDecoder().decode(encoded);
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception exception) {
            return fallback == null ? "" : fallback;
        }
    }

    private record CompressionResult(String encoded, int originalBytes, int compressedBytes) {
    }
}
