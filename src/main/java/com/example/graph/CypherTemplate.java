package com.example.graph;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CypherTemplate {

    public enum QueryIntent {
        ENTITY_LOOKUP,       // 精确查实体
        FUZZY_SEARCH,        // 模糊搜索
        TYPE_LOOKUP,         // 按类型查
        RELATION_LOOKUP,     // 查两实体间关系
        TOPIC_KNOWLEDGE,     // 按主题查知识点
        RELATED_LEARNING     // 查关联学习路径
    }

    private final String name;
    private final QueryIntent intent;
    private final String cypher;
    private final List<String> paramNames;

    // ---- 预定义模板 ----

    public static List<CypherTemplate> wikiTemplates() {
        return Arrays.asList(
            new CypherTemplate("实体精确查询", QueryIntent.ENTITY_LOOKUP,
                "MATCH (n {name: $name})-[r]-(m) RETURN n, r, m, type(r) as relType LIMIT 20",
                Arrays.asList("name")),
            new CypherTemplate("模糊搜索", QueryIntent.FUZZY_SEARCH,
                "MATCH (n) WHERE n.name CONTAINS $keyword OPTIONAL MATCH (n)-[r]-(m) RETURN n, r, m, type(r) as relType LIMIT 20",
                Arrays.asList("keyword")),
            new CypherTemplate("按类型查询", QueryIntent.TYPE_LOOKUP,
                "MATCH (n {type: $type}) RETURN n LIMIT 20",
                Arrays.asList("type")),
            new CypherTemplate("两实体关系", QueryIntent.RELATION_LOOKUP,
                "MATCH (a {name: $name1})-[r]-(b {name: $name2}) RETURN a, r, b, type(r) as relType",
                Arrays.asList("name1", "name2"))
        );
    }

    public static List<CypherTemplate> planTemplates() {
        return Arrays.asList(
            new CypherTemplate("主题知识点", QueryIntent.TOPIC_KNOWLEDGE,
                "MATCH (n) WHERE n.name CONTAINS $keyword RETURN n LIMIT 20",
                Arrays.asList("keyword")),
            new CypherTemplate("关联学习路径", QueryIntent.RELATED_LEARNING,
                "MATCH (n {name: $name})-[r]-(m) RETURN n, r, m, type(r) as relType LIMIT 15",
                Arrays.asList("name"))
        );
    }

    // ---- 构造函数 & getters ----

    public CypherTemplate(String name, QueryIntent intent, String cypher, List<String> paramNames) {
        this.name = name;
        this.intent = intent;
        this.cypher = cypher;
        this.paramNames = paramNames;
    }

    public String getName() { return name; }
    public QueryIntent getIntent() { return intent; }
    public String getCypher() { return cypher; }
    public List<String> getParamNames() { return paramNames; }

    public Map<String, Object> buildParams(Object... values) {
        Map<String, Object> params = new HashMap<>();
        for (int i = 0; i < paramNames.size() && i < values.length; i++) {
            params.put(paramNames.get(i), values[i]);
        }
        return params;
    }
}
