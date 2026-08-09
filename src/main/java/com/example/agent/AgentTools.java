package com.example.agent;

import com.example.client.DeepSeekClient;
import com.example.client.Neo4jClient;
import com.example.graph.GraphQueryService;
import com.example.graph.KgSchema;
import com.example.model.EntityNode;
import com.example.model.GraphResult;
import com.example.model.GraphRow;
import com.example.model.RelationEdge;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
public class AgentTools {

    private static final Logger log = LoggerFactory.getLogger(AgentTools.class);

    private final GraphQueryService graphQuery;
    private final DeepSeekClient deepSeek;
    private final Neo4jClient neo4j;

    public AgentTools(GraphQueryService graphQuery, DeepSeekClient deepSeek, Neo4jClient neo4j) {
        this.graphQuery = graphQuery;
        this.deepSeek = deepSeek;
        this.neo4j = neo4j;
    }

    /** 查询病例事件时间线与用药记录（用于生成病例教学时间线） */
    @Tool("查询感染病例的事件时间线与用药记录，生成病例时间线/教学案例")
    public String caseTimeline(@P("病例描述或关键词") String question) {
        List<GraphRow> evRows = neo4j.query(
            "MATCH (e:CaseEvent) RETURN e.event_date AS d, e.event_type AS t, e.title AS title, e.detail AS detail ORDER BY e.seq",
            Collections.emptyMap());
        List<GraphRow> medRows = neo4j.query(
            "MATCH (m:CaseMedication) RETURN m.drug AS drug, m.start_date AS s, m.end_date AS e, m.purpose AS p ORDER BY m.seq",
            Collections.emptyMap());
        if (evRows.isEmpty() && medRows.isEmpty()) {
            return "未找到病例记录";
        }
        StringBuilder sb = new StringBuilder("【病例事件时间线】\n");
        for (GraphRow r : evRows) {
            sb.append("- ").append(val(r, 0)).append(" ").append(val(r, 1))
              .append("：").append(val(r, 2));
            String d = val(r, 3);
            if (!d.isEmpty()) sb.append("（").append(d).append("）");
            sb.append("\n");
        }
        sb.append("\n【用药记录】\n");
        for (GraphRow r : medRows) {
            sb.append("- ").append(val(r, 0)).append(" ").append(val(r, 1))
              .append("~").append(val(r, 2)).append("（").append(val(r, 3)).append("）\n");
        }
        return sb.toString();
    }

    private String val(GraphRow row, int i) {
        Object v = row.getValues().get(i);
        return v != null ? String.valueOf(v) : "";
    }

    @Tool("百科知识问答，查询人物、事件、概念、事物等百科类信息")
    public String wikiQuery(@P("用户的问题") String question) {
        // 1. 查图谱
        GraphResult graphResult = graphQuery.queryForWiki(question);
        log.info("wikiQuery [{}] 图谱结果: nodes={}, relations={}", question,
            graphResult.getNodes() != null ? graphResult.getNodes().size() : 0,
            graphResult.getRelations() != null ? graphResult.getRelations().size() : 0);

        // 2. 图谱无结果 → 直接返回
        if (graphResult.isEmpty()) {
            return "未找到相关信息";
        }

        // 3. 图谱有结果 → 拼 Prompt 调用 DeepSeek
        String context = buildContext(graphResult);
        String systemPrompt = "你是百科知识问答助手。请严格基于以下知识图谱中的信息回答用户问题。\n"
            + "如果知识图谱信息不足以回答问题，请明确说明\"根据现有知识库，未找到完整答案\"。\n"
            + "不要编造或推测知识图谱中没有的信息。";

        try {
            return deepSeek.chat(systemPrompt + "\n\n知识图谱数据：\n" + context, question);
        } catch (Exception e) {
            return "查询服务暂时不可用，请稍后重试。";
        }
    }

    @Tool("学习计划生成，根据用户的学习目标制定学习路径和计划")
    public String planGeneration(@P("用户的学习需求") String request) {
        // 1. 查图谱中相关知识点
        GraphResult graphResult = graphQuery.queryForPlan(request);

        // 2. 图谱无结果 → 直接返回
        if (graphResult.isEmpty()) {
            return "未找到相关信息";
        }

        // 3. 图谱有结果 → 基于知识点生成学习计划
        String context = buildContext(graphResult);
        String systemPrompt = "你是学习计划制定助手。请严格基于以下知识图谱中的知识点，为用户制定学习计划。\n"
            + "计划应包括：学习阶段、每个阶段的目标、推荐学习资源、预计时间。\n"
            + "只使用知识图谱中已有的知识点，不要编造不存在的内容。\n"
            + "如果知识图谱中的知识点不足以制定完整计划，请说明局限性。";

        try {
            return deepSeek.chat(systemPrompt + "\n\n知识图谱中相关知识点：\n" + context, request);
        } catch (Exception e) {
            return "查询服务暂时不可用，请稍后重试。";
        }
    }

    @Tool("通用对话，处理闲聊、问候、或无法归类到其他工具的问题")
    public String generalChat(@P("用户的消息") String message) {
        try {
            return deepSeek.chat(
                "你是友好的助手。如果用户的问题超出你的知识范围，请引导用户提出百科问答或学习计划相关的问题。",
                message
            );
        } catch (Exception e) {
            return "你好！我是知识助手，可以帮你查询百科知识或制定学习计划。请问有什么可以帮你的？";
        }
    }

    // 将图谱结果转为文本
    private String buildContext(GraphResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 实体节点 ===\n");
        if (result.getNodes() != null) {
            for (EntityNode node : result.getNodes()) {
                sb.append("- ").append(node.getName())
                  .append(" [类型: ").append(node.getType()).append("]")
                  .append(" [来源: ").append(node.getSource()).append("]\n");
            }
        }
        sb.append("\n=== 关系 ===\n");
        if (result.getRelations() != null) {
            for (RelationEdge rel : result.getRelations()) {
                String relDisplay = KgSchema.relationDisplay(rel.getRelation());
                String detail = "";
                if (rel.getProperties() != null && !rel.getProperties().isEmpty()) {
                    StringBuilder d = new StringBuilder();
                    for (Map.Entry<String, Object> e : rel.getProperties().entrySet()) {
                        d.append(e.getKey()).append("=").append(e.getValue()).append(" ");
                    }
                    detail = " (" + d.toString().trim() + ")";
                }
                sb.append("- ").append(rel.getSourceName())
                  .append(" --[").append(relDisplay).append(detail).append("]--> ")
                  .append(rel.getTargetName()).append("\n");
            }
        }
        return sb.toString();
    }
}
