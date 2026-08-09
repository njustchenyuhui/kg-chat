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
 * 对话历史持久化（Neo4j）：ChatSession + ChatMessage，按会话保存/读取。
 */
@Service
public class ChatHistoryService {

    private final Neo4jClient neo4j;

    public ChatHistoryService(Neo4jClient neo4j) {
        this.neo4j = neo4j;
    }

    /** 保存一条消息（自动创建会话、维护 seq 顺序） */
    public void saveMessage(String sessionId, String role, String content) {
        if (sessionId == null || sessionId.isEmpty() || role == null || content == null) return;
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("sessionId", sessionId);
        p.put("role", role);
        p.put("content", content);
        String cypher =
            "MERGE (s:ChatSession {session_id: $sessionId})\n"
            + "ON CREATE SET s.title = '新对话', s.created_at = datetime(), s.next_seq = 0\n"
            + "WITH s\n"
            + "CREATE (s)-[:HAS]->(m:ChatMessage {role: $role, content: $content, seq: s.next_seq, created_at: datetime()})\n"
            + "SET s.next_seq = s.next_seq + 1, s.updated_at = datetime()";
        try {
            neo4j.write(cypher, p);
        } catch (Exception ignored) {
            // 会话保存失败不影响对话主流程
        }
    }

    /** 读取某会话的消息（按 seq 升序） */
    public List<Map<String, Object>> listMessages(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) return Collections.emptyList();
        List<GraphRow> rows = neo4j.query(
            "MATCH (s:ChatSession {session_id: $sessionId})-[:HAS]->(m:ChatMessage) "
            + "RETURN m ORDER BY m.seq", Collections.singletonMap("sessionId", sessionId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (GraphRow row : rows) {
            Object v = row.getValues().get(0);
            if (v instanceof Map) {
                Map<String, Object> msg = (Map<String, Object>) v;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("role", msg.get("role"));
                item.put("content", msg.get("content"));
                out.add(item);
            }
        }
        return out;
    }

    /** 会话列表（按最近更新排序） */
    public List<Map<String, Object>> listSessions() {
        List<GraphRow> rows = neo4j.query(
            "MATCH (s:ChatSession) RETURN s ORDER BY coalesce(s.updated_at, s.created_at) DESC", Collections.emptyMap());
        List<Map<String, Object>> out = new ArrayList<>();
        for (GraphRow row : rows) {
            Object v = row.getValues().get(0);
            if (v instanceof Map) {
                Map<String, Object> s = (Map<String, Object>) v;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("session_id", s.get("session_id"));
                item.put("title", s.get("title"));
                out.add(item);
            }
        }
        return out;
    }
}
