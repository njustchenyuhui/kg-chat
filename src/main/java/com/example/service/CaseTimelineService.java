package com.example.service;

import com.example.client.Neo4jClient;
import com.example.model.GraphRow;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 病例事件时间线（结构化，供前端渲染 SVG 时间线图）。
 */
@Service
public class CaseTimelineService {

    private final Neo4jClient neo4j;

    public CaseTimelineService(Neo4jClient neo4j) {
        this.neo4j = neo4j;
    }

    public List<Map<String, Object>> timeline() {
        List<GraphRow> rows = neo4j.query(
            "MATCH (e:CaseEvent) RETURN e.event_date AS d, e.event_type AS t, e.title AS title, e.detail AS detail ORDER BY e.seq",
            Collections.emptyMap());
        List<Map<String, Object>> out = new ArrayList<>();
        for (GraphRow row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", val(row, 0));
            m.put("type", val(row, 1));
            m.put("title", val(row, 2));
            m.put("detail", val(row, 3));
            out.add(m);
        }
        return out;
    }

    private String val(GraphRow row, int i) {
        Object v = row.getValues().get(i);
        return v != null ? String.valueOf(v) : "";
    }
}
