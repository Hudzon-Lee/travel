package com.tour.backend.service;

import com.tour.backend.model.SearchResponse;
import com.tour.backend.model.Spot;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class SpotService {

    private final DataStore dataStore;
    private final RankingService rankingService;

    public SpotService(DataStore dataStore, RankingService rankingService) {
        this.dataStore = dataStore;
        this.rankingService = rankingService;
    }

    public List<Spot> recommendTop10(String interest, String orderBy) {
        return rankingService.topK(dataStore.spots(), 10, spot -> score(spot, interest, orderBy));
    }

    public SearchResponse<Spot> search(String query, String category, String orderBy) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Spot> base = normalized.isBlank() ? dataStore.spots() : dataStore.spotByPrefix(normalized);
        List<Spot> filtered = base.stream()
                .filter(spot -> category == null || category.isBlank() || spot.category().equalsIgnoreCase(category))
                .filter(spot -> normalized.isBlank() || matches(spot, normalized))
                .sorted(resolveComparator(orderBy))
                .toList();
        return new SearchResponse<>(query, filtered.size(), filtered);
    }

    public List<Spot> allSpots() {
        return dataStore.spots();
    }

    private boolean matches(Spot spot, String query) {
        return spot.name().toLowerCase(Locale.ROOT).contains(query)
                || spot.category().toLowerCase(Locale.ROOT).contains(query)
                || spot.zone().toLowerCase(Locale.ROOT).contains(query)
                || spot.tags().stream().anyMatch(tag -> tag.toLowerCase(Locale.ROOT).contains(query));
    }

    private Comparator<Spot> resolveComparator(String orderBy) {
        if ("rating".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble(Spot::rating).reversed();
        }
        return Comparator.comparingDouble(Spot::popularity).reversed();
    }

    private double score(Spot spot, String interest, String orderBy) {
        double interestBoost = interest == null || interest.isBlank()
                ? 0
                : spot.tags().stream().anyMatch(tag -> tag.contains(interest)) ? 10 : 0;
        if ("rating".equalsIgnoreCase(orderBy)) {
            return spot.rating() * 20 + interestBoost + spot.interestScore() * 0.5;
        }
        return spot.popularity() + interestBoost + spot.interestScore() * 0.6 + spot.rating() * 8;
    }
}
