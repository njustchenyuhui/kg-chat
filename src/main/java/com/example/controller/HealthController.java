package com.example.controller;

import com.example.client.DeepSeekClient;
import com.example.client.Neo4jClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class HealthController {

    private final Neo4jClient neo4j;
    private final DeepSeekClient deepSeek;

    public HealthController(Neo4jClient neo4j, DeepSeekClient deepSeek) {
        this.neo4j = neo4j;
        this.deepSeek = deepSeek;
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        String neo4jStatus = "disconnected";
        try {
            neo4jStatus = neo4j.verifyConnectivity() ? "connected" : "disconnected";
        } catch (Exception ignored) {}

        String deepSeekStatus = "disconnected";
        try {
            deepSeek.chat("ping", "pong");
            deepSeekStatus = "connected";
        } catch (Exception ignored) {}

        Map<String, String> result = new LinkedHashMap<>();
        result.put("neo4j", neo4jStatus);
        result.put("deepseek", deepSeekStatus);
        return result;
    }
}
