package com.example.pipeline;

import com.example.client.DeepSeekClient;
import com.example.exception.BusinessException;
import com.example.model.MicroReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档解析（20260806.md 任务2）：文字/图片 → 结构化检验报告 JSON。
 * 文字类走 deepseek-chat，图片类走配置的视觉接口。
 */
@Component
public class ReportParser {

    private final DeepSeekClient deepSeek;
    private final ObjectMapper objectMapper;

    private static final String SCHEMA = ""
        + "{\"source_type\":\"\",\"specimen_id\":\"\",\"specimen_type\":\"\","
        + "\"department\":\"\",\"microbe\":\"\","
        + "\"drug_susceptibility\":[{\"drug\":\"\",\"mic\":\"\",\"interpretation\":\"\"}],"
        + "\"method\":\"\",\"report_date\":\"\",\"raw_text\":\"\"}";

    private static final String SYSTEM_PROMPT =
        "你是医学微生物检验报告解析助手。从输入文本中提取信息，严格按以下 JSON 格式输出，不要输出其他内容。\n"
        + "输出格式：\n" + SCHEMA + "\n"
        + "【提取字段】\n"
        + "1. source_type: 数据来源类型（\"检验报告\" / \"教材\"）\n"
        + "2. specimen_id: 标本编号（如有）\n"
        + "3. specimen_type: 标本类型（如\"肺泡灌洗液\"、\"血液\"、\"尿液\"）\n"
        + "4. department: 送检科室（如\"ICU\"、\"呼吸科\"）\n"
        + "5. microbe: 检出的微生物名称\n"
        + "6. drug_susceptibility: 药敏结果数组，每个元素：drug（药物名称）、mic（MIC值）、interpretation（\"S\"敏感/\"I\"中介/\"R\"耐药）\n"
        + "7. method: 鉴定方法\n"
        + "8. report_date: 报告日期\n"
        + "9. raw_text: 原始文本\n"
        + "【核心约束】\n"
        + "1. 仅提取原文中明确记载的信息，严禁补充原文中未出现的内容\n"
        + "2. 若某字段缺失，填 null 或空\n"
        + "3. 药敏结果可能存在多个药物，请全部提取\n"
        + "4. interpretation 只取 S / I / R\n"
        + "5. 只返回 JSON，不要任何解释文字";

    public ReportParser(DeepSeekClient deepSeek, ObjectMapper objectMapper) {
        this.deepSeek = deepSeek;
        this.objectMapper = objectMapper;
    }

    /** 从文字解析报告 */
    public MicroReport parseFromText(String text, String sourceType) throws Exception {
        if (text == null || text.trim().isEmpty()) {
            throw new BusinessException(0, "文件中未提取到文字");
        }
        String result = deepSeek.chat(SYSTEM_PROMPT, text);
        MicroReport report = parseJson(result);
        if (report.getRawText() == null || report.getRawText().isEmpty()) {
            report.setRawText(text);
        }
        if (report.getSourceType() == null || report.getSourceType().isEmpty()) {
            report.setSourceType(sourceType);
        }
        return report;
    }

    /** 从图片解析报告（视觉接口） */
    public MicroReport parseFromImage(String imageBase64, String mimeType, String sourceType) throws Exception {
        if (!deepSeek.hasVisionConfig()) {
            throw new BusinessException(0,
                "图片解析需要支持视觉的模型。请在 application.yml 配置 deepseek.vision-base-url / vision-api-key / vision-model"
                + "（当前 deepseek-chat 不支持图片输入）。");
        }
        String prompt = "请解析这张检验/药敏报告图片。\n" + SYSTEM_PROMPT;
        String result = deepSeek.parseImage(prompt, imageBase64, mimeType);
        MicroReport report = parseJson(result);
        if (report.getSourceType() == null || report.getSourceType().isEmpty()) {
            report.setSourceType(sourceType);
        }
        return report;
    }

    private MicroReport parseJson(String json) throws Exception {
        JsonNode root = objectMapper.readTree(extractJson(json));
        MicroReport report = new MicroReport();
        report.setSourceType(text(root, "source_type"));
        report.setSpecimenId(text(root, "specimen_id"));
        report.setSpecimenType(text(root, "specimen_type"));
        report.setDepartment(text(root, "department"));
        report.setMicrobe(text(root, "microbe"));
        report.setMethod(text(root, "method"));
        report.setReportDate(text(root, "report_date"));
        report.setRawText(text(root, "raw_text"));

        List<MicroReport.DrugSusceptibility> ds = new ArrayList<>();
        JsonNode arr = root.get("drug_susceptibility");
        if (arr != null && arr.isArray()) {
            for (JsonNode item : arr) {
                MicroReport.DrugSusceptibility d = new MicroReport.DrugSusceptibility();
                d.setDrug(text(item, "drug"));
                d.setMic(text(item, "mic"));
                d.setInterpretation(text(item, "interpretation"));
                ds.add(d);
            }
        }
        report.setDrugSusceptibility(ds);
        return report;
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
