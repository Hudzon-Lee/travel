package com.tour.backend.service;

import com.tour.backend.model.Diary;
import com.tour.backend.model.DiaryCreateRequest;
import com.tour.backend.model.SearchResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class DiaryService {

    private final DataStore dataStore;
    private final RankingService rankingService;

    public DiaryService(DataStore dataStore, RankingService rankingService) {
        this.dataStore = dataStore;
        this.rankingService = rankingService;
    }

    public List<Diary> recommend(String interest, int topK) {
        return rankingService.topK(dataStore.diaries(), topK, diary -> {
            double score = diary.popularity() + diary.rating() * 10;
            if (interest != null && !interest.isBlank() && diary.interests().stream().anyMatch(item -> item.contains(interest))) {
                score += 12;
            }
            return score;
        });
    }

    public SearchResponse<Diary> list(String destination, String orderBy) {
        List<Diary> diaries = dataStore.diaries().stream()
                .filter(diary -> destination == null || destination.isBlank() || diary.destination().equalsIgnoreCase(destination))
                .sorted(resolveComparator(orderBy))
                .toList();
        return new SearchResponse<>(destination, diaries.size(), diaries);
    }

    public SearchResponse<Diary> fullTextSearch(String query) {
        if (query == null || query.isBlank()) {
            return new SearchResponse<>("", dataStore.diaries().size(), dataStore.diaries());
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String token : query.toLowerCase(Locale.ROOT).split("\\s+")) {
            ids.addAll(dataStore.invertedDiaryIndex().getOrDefault(token, Set.of()));
        }
        List<Diary> items = dataStore.diaries().stream()
                .filter(diary -> ids.contains(diary.id()) || diary.title().contains(query) || diary.content().contains(query))
                .sorted(Comparator.comparingDouble((Diary diary) -> diary.rating() * 10 + diary.popularity()).reversed())
                .toList();
        return new SearchResponse<>(query, items.size(), items);
    }

    public Optional<Diary> exact(String title) {
        if (title == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(dataStore.diaryTitleIndex().get(title.toLowerCase(Locale.ROOT)));
    }

    public Optional<Diary> getById(String id) {
        return dataStore.diaries().stream().filter(item -> item.id().equals(id)).findFirst();
    }

    public Diary view(String diaryId) {
        try {
            return dataStore.incrementDiaryView(diaryId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "日记不存在");
        }
    }

    public Diary rate(String diaryId, double score) {
        if (score < 1 || score > 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "评分必须在 1 到 5 之间");
        }
        try {
            return dataStore.rateDiary(diaryId, score);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "日记不存在");
        }
    }

    public Object compressionStats(String diaryId) {
        Diary diary = getById(diaryId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "日记不存在"));
        int original = diary.originalBytes() > 0 ? diary.originalBytes() : diary.content().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        int compressed = diary.compressedBytes();
        double ratio = original == 0 || compressed == 0 ? 1.0 : (double) compressed / original;
        return java.util.Map.of(
                "diaryId", diary.id(),
                "title", diary.title(),
                "originalBytes", original,
                "compressedBytes", compressed,
                "compressionRatio", ratio
        );
    }

    public Diary create(DiaryCreateRequest request) {
        Diary diary = new Diary(
                dataStore.nextDiaryId(),
                request.title(),
                request.destination(),
                request.author(),
                request.content(),
                request.media() == null ? List.of() : request.media(),
                60,
                4.5,
                request.interests() == null ? List.of() : request.interests()
        );
        return dataStore.addDiary(diary);
    }

    public Diary update(String diaryId, DiaryCreateRequest request) {
        for (int i = 0; i < dataStore.diaries().size(); i++) {
            Diary current = dataStore.diaries().get(i);
            if (current.id().equals(diaryId)) {
                Diary updated = new Diary(
                        current.id(),
                        request.title(),
                        request.destination(),
                        request.author(),
                        request.content(),
                        request.media() == null ? List.of() : request.media(),
                        current.popularity(),
                        current.rating(),
                        request.interests() == null ? List.of() : request.interests(),
                        current.ratingCount(),
                        current.originalBytes(),
                        current.compressedBytes()
                );
                return dataStore.updateDiary(updated);
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "日记不存在");
    }

    public void delete(String diaryId) {
        boolean removed = dataStore.deleteDiary(diaryId);
        if (!removed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "日记不存在");
        }
    }

    public List<Diary> byAuthor(String author) {
        if (author == null || author.isBlank()) {
            return new ArrayList<>(dataStore.diaries());
        }
        return dataStore.diaries().stream().filter(item -> item.author().equalsIgnoreCase(author)).toList();
    }

    private Comparator<Diary> resolveComparator(String orderBy) {
        if ("rating".equalsIgnoreCase(orderBy)) {
            return Comparator.comparingDouble(Diary::rating).reversed();
        }
        return Comparator.comparingDouble(Diary::popularity).reversed();
    }
}
