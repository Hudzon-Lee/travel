package com.tour.backend.service;

import com.tour.backend.model.FoodStore;
import com.tour.backend.model.SearchResponse;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.HashMap;

@Service
public class FoodService {

    private final DataStore dataStore;

    public FoodService(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    public List<FoodStore> recommendTop10(String cuisine, String orderBy, String startNodeId) {
        List<FoodStore> filtered = dataStore.foodStores().stream()
                .filter(food -> cuisine == null || cuisine.isBlank() || food.cuisine().equalsIgnoreCase(cuisine))
                .toList();
        return topKWithMinHeap(filtered, 10, orderBy, startNodeId);
    }

    public SearchResponse<FoodStore> search(String query, String cuisine, String orderBy, String startNodeId) {
        String normalized = query == null ? "" : query.toLowerCase(Locale.ROOT);
        Map<String, Double> distanceMap = resolveDistanceMap(startNodeId);
        List<FoodStore> items = dataStore.foodStores().stream()
                .filter(food -> cuisine == null || cuisine.isBlank() || food.cuisine().equalsIgnoreCase(cuisine))
                .filter(food -> normalized.isBlank()
                        || food.name().toLowerCase(Locale.ROOT).contains(normalized)
                        || food.restaurant().toLowerCase(Locale.ROOT).contains(normalized)
                        || food.cuisine().toLowerCase(Locale.ROOT).contains(normalized))
                .sorted(resolveComparator(orderBy, distanceMap))
                .toList();
        return new SearchResponse<>(query, items.size(), items);
    }

    private List<FoodStore> topKWithMinHeap(List<FoodStore> items, int k, String orderBy, String startNodeId) {
        Map<String, Double> distanceMap = resolveDistanceMap(startNodeId);
        Comparator<FoodStore> worstFirst = buildWorstFirstComparator(orderBy, distanceMap);
        Comparator<FoodStore> bestFirst = resolveComparator(orderBy, distanceMap);
        PriorityQueue<FoodStore> minHeap = new PriorityQueue<>(worstFirst);

        for (FoodStore item : items) {
            if (minHeap.size() < k) {
                minHeap.offer(item);
                continue;
            }
            FoodStore currentWorst = minHeap.peek();
            if (currentWorst != null && bestFirst.compare(item, currentWorst) < 0) {
                minHeap.poll();
                minHeap.offer(item);
            }
        }

        return minHeap.stream().sorted(bestFirst).toList();
    }

    private Comparator<FoodStore> resolveComparator(String orderBy, Map<String, Double> distanceMap) {
        if ("distance".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble((FoodStore food) -> distanceMap.getOrDefault(food.nearNodeId(), Double.MAX_VALUE))
                    .thenComparing(Comparator.comparingDouble(FoodStore::rating).reversed())
                    .thenComparing(Comparator.comparingDouble(FoodStore::popularity).reversed());
        }
        if ("rating".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble(FoodStore::rating).reversed()
                    .thenComparing(Comparator.comparingDouble(FoodStore::popularity).reversed());
        }
        return Comparator.comparingDouble(FoodStore::popularity).reversed()
                .thenComparing(Comparator.comparingDouble(FoodStore::rating).reversed());
    }

    private Comparator<FoodStore> buildWorstFirstComparator(String orderBy, Map<String, Double> distanceMap) {
        if ("distance".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble((FoodStore food) -> distanceMap.getOrDefault(food.nearNodeId(), Double.MAX_VALUE))
                    .reversed()
                    .thenComparing(Comparator.comparingDouble(FoodStore::rating))
                    .thenComparing(Comparator.comparingDouble(FoodStore::popularity));
        }
        if ("rating".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble(FoodStore::rating)
                    .thenComparing(Comparator.comparingDouble(FoodStore::popularity));
        }
        return Comparator.comparingDouble(FoodStore::popularity)
                .thenComparing(Comparator.comparingDouble(FoodStore::rating));
    }

    private Map<String, Double> resolveDistanceMap(String startNodeId) {
        String start = startNodeId;
        if (start == null || start.isBlank()) {
            start = dataStore.resolveNodeId("沙河校区南门", "公共教学楼", "图书馆")
                    .orElseGet(() -> dataStore.graphNodes().keySet().stream().findFirst().orElse(""));
        }
        Map<String, Double> distanceMap = new HashMap<>();
        if (start.isBlank()) {
            return distanceMap;
        }

        PriorityQueue<NodeScore> queue = new PriorityQueue<>(Comparator.comparingDouble(NodeScore::distance));
        distanceMap.put(start, 0.0);
        queue.offer(new NodeScore(start, 0.0));
        while (!queue.isEmpty()) {
            NodeScore current = queue.poll();
            if (current.distance() > distanceMap.getOrDefault(current.nodeId(), Double.MAX_VALUE)) {
                continue;
            }
            dataStore.adjacency().getOrDefault(current.nodeId(), List.of()).forEach(edge -> {
                double nextDistance = current.distance() + edge.distance();
                if (nextDistance < distanceMap.getOrDefault(edge.to(), Double.MAX_VALUE)) {
                    distanceMap.put(edge.to(), nextDistance);
                    queue.offer(new NodeScore(edge.to(), nextDistance));
                }
            });
        }
        return distanceMap;
    }

    private record NodeScore(String nodeId, double distance) {
    }
}
