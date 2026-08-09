package com.example.service;

import com.example.client.DeepSeekClient;
import com.example.client.Neo4jClient;
import com.example.model.FactUnit;
import com.example.model.GraphRow;
import com.example.model.ValidationResult;
import com.example.pipeline.FactExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内容校验模块（doc/prompt/事实校验_prompt.md）：
 * 生成后 → 最小事实单元提取 → 图谱关系查询 → 规则模板一致性判定
 *     → 不一致/无法验证时修正 → 复检 → 通过输出 / 否则提示人工咨询。
 */
@Service
public class ContentValidator {

    private static final Logger log = LoggerFactory.getLogger(ContentValidator.class);
    private static final double RATE_TOLERANCE = 5.0; // 数值断言容忍度（百分点）

    private final FactExtractor factExtractor;
    private final Neo4jClient neo4j;
    private final DeepSeekClient deepSeek;
    private final PromptService promptService;

    public ContentValidator(FactExtractor factExtractor, Neo4jClient neo4j, DeepSeekClient deepSeek, PromptService promptService) {
        this.factExtractor = factExtractor;
        this.neo4j = neo4j;
        this.deepSeek = deepSeek;
        this.promptService = promptService;
    }

    public ValidationResult validate(String answer) {
        return validateRecursive(answer, 0);
    }

    private ValidationResult validateRecursive(String answer, int depth) {
        ValidationResult result = new ValidationResult();
        result.setAnswer(answer);

        List<FactUnit> facts;
        try {
            facts = factExtractor.extract(answer);
        } catch (Exception e) {
            log.warn("事实提取失败: {}", e.getMessage());
            result.setValidated(false);
            result.setNeedsHuman(true);
            result.getIssues().add("内容校验中事实提取失败，建议人工复核");
            return result;
        }
        if (facts.isEmpty()) {
            result.setValidated(true);
            result.setAnswer(answer);
            return result;
        }

        List<String> issues = new ArrayList<>();
        List<String> corrections = new ArrayList<>();
        List<String> partialMarks = new ArrayList<>();

        for (FactUnit f : facts) {
            Verdict v = checkFact(f);
            switch (v.kind) {
                case CONSISTENT:
                    break;
                case PARTIAL:
                    partialMarks.add(f.getClaimText() + "（图谱显示为中介/混合，仅部分一致）");
                    break;
                case INCONSISTENT:
                    issues.add(f.getClaimText());
                    corrections.add(v.actual);
                    break;
                case NOT_VERIFIABLE:
                    issues.add(f.getClaimText());
                    corrections.add("图谱中未找到「" + f.getSubject() + " → " + f.getObject() + "」的关系，请勿断言此内容或改作说明“该信息未经图谱验证”");
                    break;
            }
        }

        result.getPartialMarks().addAll(partialMarks);

        if (issues.isEmpty()) {
            result.setValidated(true);
            result.setAnswer(answer);
            return result;
        }

        // 已修正过一次仍失败 → 人工兜底
        if (depth >= 1) {
            result.setValidated(false);
            result.setNeedsHuman(true);
            result.getIssues().addAll(issues);
            result.getCorrections().addAll(corrections);
            return result;
        }

        // 修正
        String corrected = correct(answer, issues, corrections);
        if (corrected == null) {
            result.setValidated(false);
            result.setNeedsHuman(true);
            result.getIssues().addAll(issues);
            return result;
        }
        ValidationResult re = validateRecursive(corrected, depth + 1);
        re.getPartialMarks().addAll(0, partialMarks);
        if (re.isValidated()) {
            return re;
        }
        re.setValidated(false);
        re.setNeedsHuman(true);
        return re;
    }

    // ---- 规则模板判定 ----

    private Verdict checkFact(FactUnit f) {
        if (f.getSubject() == null || f.getObject() == null || f.getObject().trim().isEmpty()) {
            return Verdict.notVerifiable();
        }
        boolean numeric = f.getValue() != null && !f.getValue().trim().isEmpty();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("s", f.getSubject().trim());
        params.put("o", f.getObject().trim());

        List<GraphRow> rows;
        try {
            rows = neo4j.query(
                "MATCH (a {name: $s})-[r]->(b {name: $o}) RETURN type(r) AS rt, r",
                params);
        } catch (Exception e) {
            log.warn("图谱查询失败: {}", e.getMessage());
            return Verdict.notVerifiable();
        }
        if (rows.isEmpty()) {
            return Verdict.notVerifiable();
        }

        for (GraphRow row : rows) {
            String rt = row.getValues().size() > 0 ? String.valueOf(row.getValues().get(0)) : null;
            Object propsObj = row.getValues().size() > 1 ? row.getValues().get(1) : null;
            if (!(propsObj instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> props = (Map<String, Object>) propsObj;

            if ("SENSITIVITY_TO".equals(rt)) {
                // 数值断言（耐药率）：用 value 与图谱 resistant_rate 比较
                if (numeric) {
                    Double claimed = parseRate(f.getValue());
                    double actual = num(props.get("resistant_rate"));
                    if (claimed != null && Math.abs(claimed - actual) <= RATE_TOLERANCE) {
                        return Verdict.consistent();
                    }
                    return Verdict.inconsistent("实际耐药率 " + format(actual) + "%（图谱）");
                }
                // 类别断言：用 object（药物）查关系，derive 代表结果 S/I/R
                String result = deriveResult(props);
                boolean positive = "positive".equals(f.getDirection());
                if ("I".equals(result)) {
                    return Verdict.partial();
                }
                if ((positive && "S".equals(result)) || (!positive && "R".equals(result))) {
                    return Verdict.consistent();
                }
                return Verdict.inconsistent("图谱显示该菌-药代表结果为 " + ("S".equals(result) ? "敏感(S)" : "耐药(R)"));
            }
        }
        return Verdict.notVerifiable();
    }

    /** 取敏感/中介/耐药计数中最多者为代表结果 */
    private String deriveResult(Map<String, Object> props) {
        int s = (int) num(props.get("sensitive"));
        int i = (int) num(props.get("intermediate"));
        int r = (int) num(props.get("resistant"));
        if (i > 0 && i >= s && i >= r) return "I";
        return r > s ? "R" : "S";
    }

    // ---- 修正 ----

    private String correct(String answer, List<String> issues, List<String> corrections) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < issues.size() && i < corrections.size(); i++) {
            sb.append("- 断言：").append(issues.get(i)).append("\n  正确：").append(corrections.get(i)).append("\n");
        }
        try {
            String tmpl = promptService.loadSection("事实校验_prompt.md", "correct");
            String prompt = tmpl.replace("{answer}", answer).replace("{issues}", sb.toString().trim());
            return deepSeek.chat("你是严谨的医学知识助手，严格基于知识图谱事实修正回答。", prompt, 8000);
        } catch (Exception e) {
            log.warn("修正失败: {}", e.getMessage());
            return null;
        }
    }

    // ---- 工具 ----

    private Double parseRate(String s) {
        if (s == null) return null;
        StringBuilder num = new StringBuilder();
        boolean dot = false;
        for (char c : s.toCharArray()) {
            if (Character.isDigit(c)) {
                num.append(c);
            } else if (c == '.' && !dot) {
                num.append(c);
                dot = true;
            } else if (!num.toString().isEmpty() && num.toString().contains(".") && Character.isWhitespace(c)) {
                break;
            } else if (!num.toString().isEmpty() && c == '%') {
                break;
            }
        }
        if (num.length() == 0) return null;
        try {
            return Double.parseDouble(num.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double num(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof String) {
            try {
                return Double.parseDouble((String) o);
            } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    private String format(double d) {
        return Math.round(d * 10) / 10.0 + "";
    }

    // ---- 判定结果 ----

    enum Kind { CONSISTENT, PARTIAL, INCONSISTENT, NOT_VERIFIABLE }

    static class Verdict {
        final Kind kind;
        final String actual;
        Verdict(Kind kind, String actual) { this.kind = kind; this.actual = actual; }
        static Verdict consistent() { return new Verdict(Kind.CONSISTENT, null); }
        static Verdict partial() { return new Verdict(Kind.PARTIAL, null); }
        static Verdict inconsistent(String actual) { return new Verdict(Kind.INCONSISTENT, actual); }
        static Verdict notVerifiable() { return new Verdict(Kind.NOT_VERIFIABLE, null); }
    }
}
