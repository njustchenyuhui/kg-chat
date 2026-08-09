package com.example.client;

import com.example.config.Neo4jProperties;
import com.example.exception.BusinessException;
import com.example.model.GraphRow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Neo4j 客户端。
 * 远程实例未对外暴露 Bolt 端口（7687 不通），仅暴露 HTTP API，
 * 因此通过 POST /db/neo4j/tx/commit 执行 Cypher，而不是 Bolt 驱动。
 */
@Component
public class Neo4jClient {

    private final Neo4jProperties props;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String authHeader;

    public Neo4jClient(Neo4jProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(props.getConnectTimeout(), TimeUnit.SECONDS)
            .readTimeout(props.getReadTimeout(), TimeUnit.SECONDS)
            .build();
        this.authHeader = "Basic " + Base64.getEncoder().encodeToString(
            (props.getUsername() + ":" + props.getPassword()).getBytes(StandardCharsets.UTF_8));
    }

    // ---- 生命周期 ----

    @PostConstruct
    public void init() {
        createIndexes();
    }

    // ---- 连接验证 ----

    public boolean verifyConnectivity() {
        try {
            JsonNode result = execute("RETURN 1", Collections.emptyMap());
            return result != null;
        } catch (Exception e) {
            return false;
        }
    }

    // ---- 索引创建 ----

    private void createIndexes() {
        execute("CREATE INDEX entity_name IF NOT EXISTS FOR (n:Entity) ON (n.name)", Collections.emptyMap());
        execute("CREATE INDEX entity_type IF NOT EXISTS FOR (n:Entity) ON (n.type)", Collections.emptyMap());
        execute("CREATE INDEX entity_name_type IF NOT EXISTS FOR (n:Entity) ON (n.name, n.type)", Collections.emptyMap());
    }

    // ---- 查询 ----

    /** 执行 Cypher 查询，返回行列表 */
    public List<GraphRow> query(String cypher, Map<String, Object> params) {
        JsonNode result = execute(cypher, params != null ? params : Collections.emptyMap());
        if (result == null) {
            return Collections.emptyList();
        }

        List<GraphRow> rows = new ArrayList<>();
        JsonNode data = result.path("data");
        JsonNode columnsNode = result.path("columns");

        for (JsonNode item : data) {
            JsonNode rowValues = item.path("row");
            JsonNode meta = item.path("meta");

            List<String> columns = new ArrayList<>();
            List<Object> values = new ArrayList<>();
            List<String> types = new ArrayList<>();

            for (int i = 0; i < rowValues.size(); i++) {
                columns.add(columnsNode.size() > i ? columnsNode.get(i).asText() : "col" + i);
                JsonNode m = meta.size() > i ? meta.get(i) : null;
                String type = (m != null && m.hasNonNull("type")) ? m.get("type").asText() : null;
                types.add(type);
                values.add(toJavaValue(rowValues.get(i), type));
            }
            rows.add(new GraphRow(columns, values, types));
        }
        return rows;
    }

    /** 执行写入（MERGE / CREATE） */
    public void write(String cypher, Map<String, Object> params) {
        execute(cypher, params != null ? params : Collections.emptyMap());
    }

    // ---- 内部方法 ----

    /** HTTP API 行值 → Java 对象（节点/关系为属性 Map，其余为标量） */
    private Object toJavaValue(JsonNode v, String type) {
        if (v == null || v.isNull()) return null;
        if ("node".equals(type) || "relationship".equals(type)) {
            return objectMapper.convertValue(v, Map.class);
        }
        if (v.isTextual()) return v.asText();
        if (v.isBoolean()) return v.asBoolean();
        if (v.isIntegralNumber()) return v.asLong();
        if (v.isFloatingPointNumber()) return v.asDouble();
        if (v.isArray()) return objectMapper.convertValue(v, List.class);
        if (v.isObject()) return objectMapper.convertValue(v, Map.class);
        return v.asText();
    }

    private JsonNode execute(String cypher, Map<String, Object> params) {
        Map<String, Object> statement = new LinkedHashMap<>();
        statement.put("statement", cypher);
        statement.put("parameters", params);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("statements", Collections.singletonList(statement));

        try {
            Request request = new Request.Builder()
                .url(txEndpoint())
                .post(RequestBody.create(objectMapper.writeValueAsString(body), MediaType.parse("application/json")))
                .header("Authorization", authHeader)
                .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new IOException("Neo4j HTTP " + response.code());
                }
                JsonNode root = objectMapper.readTree(response.body().string());

                JsonNode errors = root.path("errors");
                if (errors.isArray() && errors.size() > 0) {
                    JsonNode first = errors.get(0);
                    throw new BusinessException(0, "Neo4j 执行失败: "
                        + first.path("code").asText() + " - " + first.path("message").asText());
                }

                JsonNode results = root.path("results");
                return results.size() > 0 ? results.get(0) : null;
            }
        } catch (IOException e) {
            throw new BusinessException(0, "Neo4j 连接失败: " + e.getMessage());
        }
    }

    private String txEndpoint() {
        String url = props.getHttpUrl();
        if (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url + "/db/neo4j/tx/commit";
    }
}
