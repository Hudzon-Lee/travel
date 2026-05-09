package com.tour.backend.controller;

import com.tour.backend.model.Diary;
import com.tour.backend.model.DiaryCreateRequest;
import com.tour.backend.model.SearchResponse;
import com.tour.backend.service.DiaryService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/diaries")
public class DiaryController {

    private final DiaryService diaryService;

    public DiaryController(DiaryService diaryService) {
        this.diaryService = diaryService;
    }

    @GetMapping("/recommend")
    public List<Diary> recommend(@RequestParam(required = false) String interest,
                                 @RequestParam(defaultValue = "10") int topK) {
        return diaryService.recommend(interest, topK);
    }

    @GetMapping
    public SearchResponse<Diary> list(@RequestParam(required = false) String destination,
                                      @RequestParam(defaultValue = "popularity") String orderBy) {
        return diaryService.list(destination, orderBy);
    }

    @GetMapping("/search")
    public SearchResponse<Diary> search(@RequestParam(required = false) String query) {
        return diaryService.fullTextSearch(query);
    }

    @GetMapping("/exact")
    public ResponseEntity<Diary> exact(@RequestParam String title) {
        return diaryService.exact(title).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{diaryId}")
    public ResponseEntity<Diary> get(@PathVariable String diaryId) {
        return diaryService.getById(diaryId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/author")
    public List<Diary> author(@RequestParam(required = false) String name) {
        return diaryService.byAuthor(name);
    }

    @PostMapping
    public Diary create(@Valid @RequestBody DiaryCreateRequest request) {
        return diaryService.create(request);
    }

    @PutMapping("/{diaryId}")
    public Diary update(@PathVariable String diaryId, @Valid @RequestBody DiaryCreateRequest request) {
        return diaryService.update(diaryId, request);
    }

    @DeleteMapping("/{diaryId}")
    public void delete(@PathVariable String diaryId) {
        diaryService.delete(diaryId);
    }
}
