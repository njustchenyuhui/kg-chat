package com.example.pipeline;

import com.example.client.DeepSeekClient;
import com.example.graph.KgSchema;
import com.example.model.ExtractedTriple;
import com.example.model.MicroReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 实体和关系抽取（20260806.md 任务3）：结构化报告 JSON → 三元组。
 * LLM 抽取全部关系；另从报告 drug_susceptibility 确定性补齐 Microbe→Drug 三元组，保证药敏不遗漏。
 */
@Component
public class TripleExtractor {

    private final DeepSeekClient deepSeek;
    private final ObjectMapper objectMapper;

    private static final String SYSTEM_PROMPT =
        "你是知识图谱实体关系抽取助手。基于输入的检验报告 JSON，抽取实体和关系，严格按 JSON 输出。\n"
        + "【实体类型】Microbe（微生物）、Drug（抗菌药物）、Method（检验方法）、Phenotype（耐药表型）、Disease（疾病）、Reference（参考来源）\n"
        + "【关系类型】\n"
        + "- 微生物对药物敏感性（Microbe → Drug），属性：result（S/I/R）、mic（MIC值）\n"
        + "- 微生物可通过检验方法检测（Microbe → Method），属性：可选\n"
        + "- 微生物产生耐药表型（Microbe → Phenotype），属性：可选\n"
        + "- 感染引起（Microbe → Disease），属性：可选\n"
        + "- 推荐治疗（Reference → Microbe），属性：可选\n"
        + "【输出格式】\n"
        + "{\"triples\":[{\"head\":\"\",\"head_type\":\"\",\"relation\":\"\",\"tail\":\"\",\"tail_type\":\"\","
        + "\"properties\":{},\"extraction_confidence\":0.9}],\"total_triples\":N}\n"
        + "【核心约束】\n"
        + "1. 只针对输入 JSON 中记载的内容抽取，不得推断、猜测、添加不存在的内容\n"
        + "2. 微生物与每个药物的药敏关系都要抽，result/mic 来自报告的 drug_susceptibility\n"
        + "3. relation 使用中文名（对_药物_敏感性 / 可通过_方法_鉴定 / 产生_耐药表型 / 感染_引起 / 推荐_治疗）\n"
        + "4. 每条三元组给出 0-1 的 extraction_confidence\n"
        + "5. 只返回 JSON，不要解释文字";

    public TripleExtractor(DeepSeekClient deepSeek, ObjectMapper objectMapper) {
        this.deepSeek = deepSeek;
        this.objectMapper = objectMapper;
    }

    public List<ExtractedTriple> extract(MicroReport report, String sourceRecordId) throws Exception {
        String inputJson = objectMapper.writeValueAsString(report);
        String result = deepSeek.chat(SYSTEM_PROMPT, inputJson);

        List<ExtractedTriple> triples = parseJson(result, sourceRecordId);
        triples.addAll(supplementDrugSusceptibility(report, sourceRecordId, triples));
        return triples;
    }

    /** 从 drug_susceptibility 确定性生成 Microbe→Drug 三元组，补充 LLM 可能遗漏的 */
    private List<ExtractedTriple> supplementDrugSusceptibility(MicroReport report, String recordId,
            List<ExtractedTriple> existing) {
        List<ExtractedTriple> add = new ArrayList<>();
        String microbe = report.getMicrobe();
        if (microbe == null || microbe.trim().isEmpty() || report.getDrugSusceptibility() == null) {
            return add;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (ExtractedTriple t : existing) {
            if (t.getHeadType() != null && t.getHeadType().equals("Microbe")) {
                seen.add(t.getHead() + "|" + t.getTail());
            }
        }
        for (MicroReport.DrugSusceptibility ds : report.getDrugSusceptibility()) {
            if (ds.getDrug() == null || ds.getDrug().trim().isEmpty()) continue;
            String key = microbe + "|" + ds.getDrug();
            if (seen.contains(key)) continue;
            ExtractedTriple t = new ExtractedTriple();
            t.setHead(microbe);
            t.setHeadType("Microbe");
            t.setRelation("对_药物_敏感性");
            t.setTail(ds.getDrug());
            t.setTailType("Drug");
            Map<String, Object> props = new LinkedHashMap<>();
            if (ds.getInterpretation() != null) props.put("result", ds.getInterpretation());
            if (ds.getMic() != null) props.put("mic", ds.getMic());
            t.setProperties(props);
            t.setSourceRecordId(recordId);
            t.setExtractionConfidence(0.98); // 结构化字段直接映射，置信度高
            add.add(t);
            seen.add(key);
        }
        return add;
    }

    private List<ExtractedTriple> parseJson(String json, String sourceRecordId) throws Exception {
        List<ExtractedTriple> triples = new ArrayList<>();
        JsonNode root = objectMapper.readTree(extractJson(json));
        JsonNode arr = root.get("triples");
        if (arr == null || !arr.isArray()) return triples;
        for (JsonNode item : arr) {
            ExtractedTriple t = new ExtractedTriple();
            t.setHead(text(item, "head"));
            t.setHeadType(KgSchema.normalizeNodeType(text(item, "head_type")));
            t.setRelation(text(item, "relation"));
            t.setTail(text(item, "tail"));
            t.setTailType(KgSchema.normalizeNodeType(text(item, "tail_type")));
            t.setSourceRecordId(sourceRecordId);

            JsonNode props = item.get("properties");
            if (props != null && props.isObject()) {
                t.setProperties(objectMapper.convertValue(props, Map.class));
            }
            JsonNode conf = item.get("extraction_confidence");
            if (conf != null && conf.isNumber()) {
                t.setExtractionConfidence(conf.asDouble());
            } else {
                t.setExtractionConfidence(0.8);
            }
            triples.add(t);
        }
        return triples;
    }

    private String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v != null && !v.isNull()) ? v.asText() : null;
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
}
