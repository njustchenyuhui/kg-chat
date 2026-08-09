package com.example.pipeline;

import com.example.client.DeepSeekClient;
import com.example.model.FactUnit;
import com.example.service.PromptService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 最小事实单元提取：从回答中提取「主语+谓语+宾语+断言方向」的事实单元。
 */
@Component
public class FactExtractor {

    private final DeepSeekClient deepSeek;
    private final PromptService promptService;
    private final ObjectMapper objectMapper;

    public FactExtractor(DeepSeekClient deepSeek, PromptService promptService, ObjectMapper objectMapper) {
        this.deepSeek = deepSeek;
        this.promptService = promptService;
        this.objectMapper = objectMapper;
    }

    public List<FactUnit> extract(String answer) throws Exception {
        String sys = promptService.loadSection("事实校验_prompt.md", "fact_extract");
        String result = deepSeek.chat(sys, "回答文本：\n" + answer, 8000);
        return parseFacts(result);
    }

    private List<FactUnit> parseFacts(String raw) throws Exception {
        List<FactUnit> list = new ArrayList<>();
        JsonNode root = objectMapper.readTree(extractJson(raw));
        JsonNode facts = root.get("facts");
        if (facts == null || !facts.isArray()) return list;
        for (JsonNode f : facts) {
            FactUnit unit = new FactUnit();
            unit.setSubject(text(f, "subject"));
            unit.setPredicate(text(f, "predicate"));
            unit.setObject(text(f, "object"));
            unit.setValue(text(f, "value"));
            unit.setDirection(text(f, "direction"));
            unit.setClaimText(text(f, "claimText"));
            if (unit.getSubject() != null && !unit.getSubject().isEmpty()
                    && unit.getPredicate() != null && !unit.getPredicate().isEmpty()) {
                list.add(unit);
            }
        }
        return list;
    }

    private String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v != null && !v.isNull()) ? v.asText() : null;
    }

    private String extractJson(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int fenceStart = s.indexOf("```");
        if (fenceStart >= 0) {
            int newline = s.indexOf('\n', fenceStart);
            int fenceEnd = s.indexOf("```", newline + 1);
            if (newline >= 0 && fenceEnd > newline) s = s.substring(newline + 1, fenceEnd).trim();
        }
        int brace = s.indexOf('{');
        int lastBrace = s.lastIndexOf('}');
        if (brace >= 0 && lastBrace > brace) s = s.substring(brace, lastBrace + 1).trim();
        return s;
    }
}
