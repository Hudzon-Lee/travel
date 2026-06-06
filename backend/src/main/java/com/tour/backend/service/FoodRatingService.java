package com.tour.backend.service;

import com.tour.backend.model.FoodRatingRequest;
import com.tour.backend.model.FoodRatingSummary;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class FoodRatingService {

    private final Map<String, RatingAccumulator> ratings = new ConcurrentHashMap<>();

    public FoodRatingSummary rate(FoodRatingRequest request) {
        RatingAccumulator accumulator = ratings.compute(request.placeId(), (id, current) -> {
            RatingAccumulator next = current == null ? new RatingAccumulator(request.placeName(), 0, 0) : current;
            next.add(request.score());
            return next;
        });
        return toSummary(request.placeId(), accumulator);
    }

    public FoodRatingSummary summary(String placeId) {
        RatingAccumulator accumulator = ratings.get(placeId);
        return accumulator == null ? null : toSummary(placeId, accumulator);
    }

    private FoodRatingSummary toSummary(String placeId, RatingAccumulator accumulator) {
        return new FoodRatingSummary(placeId, accumulator.placeName, accumulator.average(), accumulator.count);
    }

    private static final class RatingAccumulator {
        private final String placeName;
        private int count;
        private int total;

        private RatingAccumulator(String placeName, int count, int total) {
            this.placeName = placeName;
            this.count = count;
            this.total = total;
        }

        private void add(int score) {
            this.count += 1;
            this.total += score;
        }

        private double average() {
            return count == 0 ? 0 : Math.round((total * 10.0 / count)) / 10.0;
        }
    }
}
