package com.example.controller;

import com.example.client.Neo4jClient;
import com.example.graph.KgSchema;
import com.example.model.GraphEdge;
import com.example.model.GraphNode;
import com.example.model.GraphRow;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 图谱展示接口（20260806.md 任务5/6）。
 * /api/graph 返回全部类型化节点与关系，并标记最近一次导入新产生的节点/关系。
 */
@RestController
@RequestMapping("/api/graph")
public class GraphController {

    private final Neo4jClient neo4j;

    public GraphController(Neo4jClient neo4j) {
        this.neo4j = neo4j;
    }

    @GetMapping
    public Map<String, Object> graph() {
        String latestBatch = latestBatchId();

        List<GraphNode> nodes = new ArrayList<>();
        List<GraphEdge> edges = new ArrayList<>();

        // 1. 全部类型化节点
        List<GraphRow> nodeRows = neo4j.query(
            "MATCH (n) WHERE n:Microbe OR n:Drug OR n:Method OR n:Phenotype OR n:Disease "
            + "OR n:Specimen OR n:Department OR n:Reference "
            + "RETURN labels(n)[0] AS nType, n", Collections.emptyMap());
        for (GraphRow row : nodeRows) {
            Map<String, Object> props = mapAt(row, 1);
            String type = strAt(row, 0);
            if (type == null || props == null) continue;
            nodes.add(toNode(type, props, latestBatch));
        }

        // 2. 类型化关系（含端点）
        List<GraphRow> edgeRows = neo4j.query(
            "MATCH (a)-[r]->(b) "
            + "WHERE type(r) IN ['SENSITIVITY_TO','DETECTED_BY','PRODUCES_PHENOTYPE','CAUSES_INFECTION',"
            + "'ISOLATED_FROM','REPORTED_IN','RECOMMENDED_TREATMENT'] "
            + "RETURN labels(a)[0] AS aType, a, type(r) AS rType, r, labels(b)[0] AS bType, b",
            Collections.emptyMap());
        for (GraphRow row : edgeRows) {
            String aType = strAt(row, 0);
            String rType = strAt(row, 2);
            String bType = strAt(row, 4);
            Map<String, Object> aProps = mapAt(row, 1);
            Map<String, Object> rProps = mapAt(row, 3);
            Map<String, Object> bProps = mapAt(row, 5);
            if (aType == null || bType == null || rType == null || aProps == null || bProps == null) continue;

            String sourceId = nodeId(aType, aProps);
            String targetId = nodeId(bType, bProps);

            GraphEdge edge = new GraphEdge();
            edge.setId(sourceId + "--" + rType + "-->" + targetId);
            edge.setSource(sourceId);
            edge.setTarget(targetId);
            edge.setRelation(rType);
            edge.setDisplayRelation(KgSchema.relationDisplay(rType));
            edge.setProperties(rProps);
            edge.setNew(batchMatches(rProps, latestBatch));
            edges.add(edge);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodes", nodes);
        result.put("edges", edges);
        result.put("latestBatchId", latestBatch);
        return result;
    }

    /** 已导入的报告列表 */
    @GetMapping("/reports")
    public List<Map<String, Object>> reports() {
        List<GraphRow> rows = neo4j.query(
            "MATCH (rpt:Report) RETURN rpt ORDER BY rpt.created_at DESC", Collections.emptyMap());
        List<Map<String, Object>> list = new ArrayList<>();
        for (GraphRow row : rows) {
            Object v = row.getValues().get(0);
            if (v instanceof Map) {
                list.add((Map<String, Object>) v);
            }
        }
        return list;
    }

    /** 图谱 Schema：节点/关系类型定义 + 中文显示名 */
    @GetMapping("/types")
    public Map<String, Object> types() {
        List<Map<String, Object>> nodeTypes = new ArrayList<>();
        for (String t : KgSchema.NODE_TYPES) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", t);
            m.put("display", KgSchema.nodeTypeDisplay(t));
            m.put("keyProperty", KgSchema.keyProperty(t));
            nodeTypes.add(m);
        }
        List<Map<String, Object>> relTypes = new ArrayList<>();
        for (Map.Entry<String, String> e : KgSchema.RELATION_DISPLAY.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", e.getKey());
            m.put("display", e.getValue());
            relTypes.add(m);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodeTypes", nodeTypes);
        result.put("relationTypes", relTypes);
        return result;
    }

    /** 最近导入的批次 ID（取最新的 Report 节点） */
    private String latestBatchId() {
        try {
            List<GraphRow> rows = neo4j.query(
                "MATCH (rpt:Report) RETURN rpt.import_batch_id AS batchId, rpt.created_at AS created "
                + "ORDER BY rpt.created_at DESC LIMIT 1", Collections.emptyMap());
            if (!rows.isEmpty() && rows.get(0).getValues().get(0) != null) {
                return String.valueOf(rows.get(0).getValues().get(0));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private GraphNode toNode(String type, Map<String, Object> props, String latestBatch) {
        GraphNode node = new GraphNode();
        node.setId(nodeId(type, props));
        Object name = props.get("name") != null ? props.get("name") : props.get(KgSchema.keyProperty(type));
        node.setLabel(name != null ? String.valueOf(name) : String.valueOf(props.get("name")));
        node.setType(type);
        node.setTypeDisplay(KgSchema.nodeTypeDisplay(type));
        node.setProperties(props);
        node.setNew(batchMatches(props, latestBatch));
        return node;
    }

    private String nodeId(String type, Map<String, Object> props) {
        Object name = props.get("name");
        Object key = props.get(KgSchema.keyProperty(type));
        Object v = name != null ? name : key;
        return type + "::" + String.valueOf(v);
    }

    private boolean batchMatches(Map<String, Object> props, String latestBatch) {
        return latestBatch != null && props != null
            && latestBatch.equals(props.get("import_batch_id"));
    }

    private Map<String, Object> mapAt(GraphRow row, int index) {
        Object v = row.getValues().get(index);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    private String strAt(GraphRow row, int index) {
        Object v = row.getValues().get(index);
        return v != null ? String.valueOf(v) : null;
    }
}
