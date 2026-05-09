package com.tour.backend.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.ToDoubleFunction;

@Service
public class RankingService {

    public <T> List<T> topK(List<T> items, int k, ToDoubleFunction<T> scoreFunction) {
        PriorityQueue<T> minHeap = new PriorityQueue<>(Comparator.comparingDouble(scoreFunction));
        for (T item : items) {
            if (minHeap.size() < k) {
                minHeap.offer(item);
                continue;
            }
            T peek = minHeap.peek();
            if (peek != null && scoreFunction.applyAsDouble(item) > scoreFunction.applyAsDouble(peek)) {
                minHeap.poll();
                minHeap.offer(item);
            }
        }
        List<T> result = new ArrayList<>(minHeap);
        result.sort(Comparator.comparingDouble(scoreFunction).reversed());
        return result;
    }
}
