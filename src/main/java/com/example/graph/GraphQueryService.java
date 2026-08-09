package com.example.graph;

import com.example.client.DeepSeekClient;
import com.example.client.Neo4jClient;
import com.example.model.EntityNode;
import com.example.model.GraphResult;
import com.example.model.GraphRow;
import com.example.model.RelationEdge;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class GraphQueryService {

    private static final Logger log = LoggerFactory.getLogger(GraphQueryService.class);

    private final Neo4jClient neo4j;
    private final DeepSeekClient deepSeek;
    private final ObjectMapper objectMapper;

    // 安全校验：只允许 MATCH...RETURN
    private static final Pattern SAFE_CYPHER = Pattern.compile(
        "^MATCH\\s[\\s\\S]*RETURN\\s[\\s\\S]*$", Pattern.CASE_INSENSITIVE);

    // 禁止的关键字
    private static final Set<String> FORBIDDEN = new HashSet<>(Arrays.asList(
        "CREATE", "DELETE", "DETACH", "MERGE", "SET", "REMOVE", "DROP", "LOAD"));

    public GraphQueryService(Neo4jClient neo4j, DeepSeekClient deepSeek, ObjectMapper objectMapper) {
        this.neo4j = neo4j;
        this.deepSeek = deepSeek;
        this.objectMapper = objectMapper;
    }

    // ---- 对外接口 ----

    /** 百科查询 */
    public GraphResult queryForWiki(String question) {
        return executeWithTemplates(question, CypherTemplate.wikiTemplates());
    }

    /** 学习计划查询 */
    public GraphResult queryForPlan(String request) {
        return executeWithTemplates(request, CypherTemplate.planTemplates());
    }

    // ---- 模板匹配与执行 ----

    private GraphResult executeWithTemplates(String question, List<CypherTemplate> templates) {
        // 1. 从问题中提取关键词和意图
        ExtractedInfo info = extractInfo(question);

        // 2. 尝试匹配模板
        for (CypherTemplate tpl : templates) {
            if (tpl.getIntent() == info.getIntent()) {
                Map<String, Object> params = info.toParams(tpl);
                if (params != null && !params.isEmpty()) {
                    try {
                        List<GraphRow> rows = neo4j.query(tpl.getCypher(), params);
                        log.debug("模板查询 [{}] 返回 {} 行: {}", tpl.getName(), rows.size(), tpl.getCypher());
                        if (!rows.isEmpty()) {
                            return buildResult(rows);
                        }
                    } catch (Exception e) {
                        // 参数不全（如缺 name2）或查询失败时跳过，继续下一个模板/兜底
                        log.warn("模板查询 [{}] 执行失败，跳过: {}", tpl.getName(), e.getMessage());
                    }
                }
            }
        }

        // 3. 模板无匹配或无结果 → 尝试模糊搜索兜底
        if (info.getKeyword() != null) {
            CypherTemplate fuzzy = findFuzzyTemplate(templates);
            if (fuzzy != null) {
                try {
                    List<GraphRow> rows = neo4j.query(fuzzy.getCypher(),
                        Collections.singletonMap("keyword", info.getKeyword()));
                    log.debug("模糊搜索返回 {} 行: {}", rows.size(), fuzzy.getCypher());
                    if (!rows.isEmpty()) {
                        return buildResult(rows);
                    }
                } catch (Exception e) {
                    log.warn("模糊搜索执行失败，跳过: {}", e.getMessage());
                }
            }
        }

        // 4. LLM 生成 Cypher 兜底
        try {
            String cypher = generateCypherByLLM(question);
            if (cypher != null && isSafeCypher(cypher)) {
                List<GraphRow> rows = neo4j.query(cypher, Collections.emptyMap());
                if (!rows.isEmpty()) {
                    return buildResult(rows);
                }
            }
        } catch (Exception ignored) {
            // LLM 兜底失败，返回空
        }

        return GraphResult.empty();
    }

    // ---- 信息提取（用 DeepSeek 做轻量 NER） ----

    private ExtractedInfo extractInfo(String question) {
        // 用 DeepSeek 快速提取实体和意图，max_tokens 很小
        try {
            String prompt = String.format(
                "从以下问题中提取信息，返回 JSON：\n"
                + "{\"keyword\": \"核心关键词\", \"entities\": [\"实体1\",\"实体2\"], "
                + "\"intent\": \"ENTITY_LOOKUP/FUZZY_SEARCH/TYPE_LOOKUP/RELATION_LOOKUP/TOPIC_KNOWLEDGE/RELATED_LEARNING\"}\n"
                + "只返回 JSON，不要其他内容。\n"
                + "问题：%s",
                question);
            String result = deepSeek.chat("你是信息提取助手。", prompt);
            // 解析 JSON → ExtractedInfo（解析失败时以原问题作模糊关键词兜底）
            return parseExtractedInfo(result, question);
        } catch (Exception e) {
            return ExtractedInfo.fuzzy(question);
        }
    }

    // ---- Cypher 安全校验 ----

    private boolean isSafeCypher(String cypher) {
        String upper = cypher.toUpperCase();
        for (String kw : FORBIDDEN) {
            if (upper.contains(kw)) return false;
        }
        return SAFE_CYPHER.matcher(cypher.trim()).matches();
    }

    private String generateCypherByLLM(String question) throws Exception {
        String prompt = String.format(
            "根据用户问题生成 Neo4j Cypher 查询语句。\n"
            + "规则：\n"
            + "1. 只生成 MATCH ... RETURN ... 语句\n"
            + "2. 节点标签统一用 Entity\n"
            + "3. 关系类型用 RELATES\n"
            + "4. 不要使用 CREATE/DELETE/MERGE/SET\n"
            + "5. 只返回 Cypher 语句，不要解释\n"
            + "问题：%s",
            question);
        return deepSeek.chat("你是 Cypher 查询生成器。", prompt).trim();
    }

    // ---- 结果构建 ----

    private GraphResult buildResult(List<GraphRow> rows) {
        GraphResult result = new GraphResult();
        Set<String> seenNodes = new HashSet<>();
        List<EntityNode> nodes = new ArrayList<>();
        List<RelationEdge> relations = new ArrayList<>();

        for (GraphRow row : rows) {
            List<Object> values = row.getValues();
            List<String> types = row.getTypes();

            // 1. 收集本行中的节点（HTTP API 行值即节点属性 Map）
            List<EntityNode> rowNodes = new ArrayList<>();
            for (int i = 0; i < values.size(); i++) {
                if ("node".equals(types.get(i)) && values.get(i) instanceof Map) {
                    Map<?, ?> props = (Map<?, ?>) values.get(i);
                    EntityNode en = new EntityNode();
                    en.setName(asString(props.get("name")));
                    en.setType(asString(props.get("type")));
                    en.setUuid(asString(props.get("uuid")));
                    en.setSource(asString(props.get("source")));
                    rowNodes.add(en);
                    String key = en.getName() + en.getType();
                    if (seenNodes.add(key)) {
                        nodes.add(en);
                    }
                }
            }

            // 2. 处理关系：HTTP API 行值只含属性、无 start/end 端点，
            //    按行内节点顺序配对（模板均为 RETURN a, r, b 形式）
            for (int i = 0; i < values.size(); i++) {
                if ("relationship".equals(types.get(i)) && values.get(i) instanceof Map) {
                    Map<?, ?> props = (Map<?, ?>) values.get(i);
                    RelationEdge re = new RelationEdge();
                    Object relationType = props.get("type");
                    re.setRelation(relationType != null ? String.valueOf(relationType) : "RELATED_TO");
                    re.setProperties(relationProps(props));
                    if (!rowNodes.isEmpty()) {
                        re.setSourceName(rowNodes.get(0).getName());
                        re.setTargetName(rowNodes.get(rowNodes.size() - 1).getName());
                    }
                    relations.add(re);
                }
            }
        }

        result.setNodes(nodes);
        result.setRelations(relations);
        result.setEmpty(nodes.isEmpty());
        return result;
    }

    private String asString(Object o) {
        return o != null ? String.valueOf(o) : "";
    }

    /** 关系属性：过滤溯源/元数据字段，保留 result/mic 等业务属性 */
    private Map<String, Object> relationProps(Map<?, ?> props) {
        Map<String, Object> out = new HashMap<>();
        if (props == null) return out;
        for (Map.Entry<?, ?> e : props.entrySet()) {
            String k = String.valueOf(e.getKey());
            if ("type".equals(k) || "import_batch_id".equals(k) || "source_record_id".equals(k)
                    || "extraction_confidence".equals(k)) {
                continue;
            }
            if (e.getValue() != null) {
                out.put(k, e.getValue());
            }
        }
        return out;
    }

    private CypherTemplate findFuzzyTemplate(List<CypherTemplate> templates) {
        for (CypherTemplate tpl : templates) {
            if (tpl.getIntent() == CypherTemplate.QueryIntent.FUZZY_SEARCH
                    || tpl.getIntent() == CypherTemplate.QueryIntent.TOPIC_KNOWLEDGE) {
                return tpl;
            }
        }
        return null;
    }

    // ---- JSON 解析：DeepSeek 返回的抽取结果 → ExtractedInfo ----

    private ExtractedInfo parseExtractedInfo(String json, String fallbackKeyword) {
        ExtractedInfo info = new ExtractedInfo();
        try {
            JsonNode root = objectMapper.readTree(extractJson(json));

            JsonNode keyword = root.get("keyword");
            info.keyword = keyword != null && !keyword.isNull() && !keyword.asText().trim().isEmpty()
                ? keyword.asText().trim() : null;

            JsonNode entities = root.get("entities");
            List<String> entityList = new ArrayList<>();
            if (entities != null && entities.isArray()) {
                for (JsonNode en : entities) {
                    String name = en.asText().trim();
                    if (!name.isEmpty()) {
                        entityList.add(name);
                    }
                }
            }
            info.entities = entityList;

            // 关键词缺失时用第一个实体兜底，保证模糊搜索可用
            if (info.keyword == null && !entityList.isEmpty()) {
                info.keyword = entityList.get(0);
            }

            JsonNode intent = root.get("intent");
            info.intent = intent != null && !intent.isNull()
                ? parseIntent(intent.asText()) : CypherTemplate.QueryIntent.ENTITY_LOOKUP;
        } catch (Exception e) {
            // 解析失败 → 以原问题作模糊关键词退化
            return ExtractedInfo.fuzzy(fallbackKeyword);
        }
        return info;
    }

    /** 去掉 LLM 输出可能带的 ```json ... ``` 围栏 */
    private String extractJson(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.startsWith("```")) {
            int first = s.indexOf('\n');
            int last = s.lastIndexOf("```");
            if (first >= 0 && last > first) {
                s = s.substring(first + 1, last).trim();
            }
        }
        return s;
    }

    private CypherTemplate.QueryIntent parseIntent(String raw) {
        try {
            return CypherTemplate.QueryIntent.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return CypherTemplate.QueryIntent.FUZZY_SEARCH;
        }
    }

    // ---- 内部类 ----

    private static class ExtractedInfo {
        private String keyword;
        private List<String> entities;
        private CypherTemplate.QueryIntent intent;

        static ExtractedInfo fuzzy(String question) {
            ExtractedInfo info = new ExtractedInfo();
            info.keyword = question.length() > 50 ? question.substring(0, 50) : question;
            info.entities = Collections.emptyList();
            info.intent = CypherTemplate.QueryIntent.FUZZY_SEARCH;
            return info;
        }

        String getKeyword() {
            return keyword;
        }

        CypherTemplate.QueryIntent getIntent() {
            return intent;
        }

        Map<String, Object> toParams(CypherTemplate tpl) {
            Map<String, Object> params = new HashMap<>();
            List<String> names = tpl.getParamNames();
            if (names.contains("name") && entities != null && !entities.isEmpty())
                params.put("name", entities.get(0));
            if (names.contains("name1") && entities != null && entities.size() >= 1)
                params.put("name1", entities.get(0));
            if (names.contains("name2") && entities != null && entities.size() >= 2)
                params.put("name2", entities.get(1));
            if (names.contains("keyword") && keyword != null)
                params.put("keyword", keyword);
            if (names.contains("type") && entities != null && !entities.isEmpty())
                params.put("type", entities.get(0));
            return params;
        }
    }
}
