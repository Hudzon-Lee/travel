package com.tour.backend.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class TrieNode {
    private final Map<Character, TrieNode> children = new HashMap<>();
    private final Set<String> spotIds = new HashSet<>();

    public Map<Character, TrieNode> children() {
        return children;
    }

    public Set<String> spotIds() {
        return spotIds;
    }
}
