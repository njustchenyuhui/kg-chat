package com.example.service;

import com.example.client.DeepSeekClient;
import com.example.client.Neo4jClient;
import com.example.model.ClsiBreakpoint;
import com.example.model.ImportResult;
import com.example.pipeline.ExcelTextDumper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 药敏试验标准（CLSI_M100）解析与图谱更新。
 * LLM 按 doc/prompt/CLSI_M100解析_prompt.md 从 xlsx 单元格文本中提取各微生物组×药物的 S/SDD/I/R 断点，
 * 再把标准断点写入图谱中对应 菌-药 SENSITIVITY_TO 关系的 std_* 属性。
 */
@Service
public class ClsiImportService {

    private static final Logger log = LoggerFactory.getLogger(ClsiImportService.class);

    private final ExcelTextDumper dumper;
    private final PromptService promptService;
    private final DeepSeekClient deepSeek;
    private final Neo4jClient neo4j;
    private final ObjectMapper objectMapper;

    public ClsiImportService(ExcelTextDumper dumper, PromptService promptService, DeepSeekClient deepSeek,
                             Neo4jClient neo4j, ObjectMapper objectMapper) {
        this.dumper = dumper;
        this.promptService = promptService;
        this.deepSeek = deepSeek;
        this.neo4j = neo4j;
        this.objectMapper = objectMapper;
    }

    public ImportResult importClsi(byte[] bytes, String filename) throws Exception {
        String batchId = UUID.randomUUID().toString();
        ImportResult result = new ImportResult();
        result.setBatchId(batchId);

        String dump = dumper.dump(bytes, filename);
        String prompt = promptService.load("CLSI_M100解析_prompt.md");
        String json = deepSeek.chat(prompt, dump, 16000);

        List<ClsiBreakpoint> bps = parseBreakpoints(json);
        int updated = updateGraph(bps, batchId);

        result.setTripleCount(bps.size());
        result.setRelationCount(updated);
        result.setNodeCount(0);
        result.setSuccess(true);
        log.info("CLSI 解析完成：{} 条断点，更新 {} 条菌药关系", bps.size(), updated);
        return result;
    }

    private List<ClsiBreakpoint> parseBreakpoints(String raw) throws Exception {
        JsonNode root = objectMapper.readTree(extractJson(raw));
        List<ClsiBreakpoint> list = new ArrayList<>();
        JsonNode tables = root.get("tables");
        if (tables == null || !tables.isArray()) return list;
        for (JsonNode table : tables) {
            String group = table.path("organism_group").asText("");
            String tableNo = table.path("table_no").asText("");
            JsonNode drugs = table.get("drugs");
            if (drugs == null || !drugs.isArray()) continue;
            for (JsonNode d : drugs) {
                String drug = d.path("drug").asText("");
                if (drug.isEmpty()) continue;
                ClsiBreakpoint bp = new ClsiBreakpoint();
                bp.setOrganismGroup(group);
                bp.setTableNo(tableNo);
                bp.setDrug(normalizeDrug(drug));
                bp.setDiscContent(d.path("disc_content").asText(null));
                fillBreakpoints(bp, d.get("mic_breakpoints"), d.get("zone_breakpoints"));
                list.add(bp);
            }
        }
        return list;
    }

    private void fillBreakpoints(ClsiBreakpoint bp, JsonNode mic, JsonNode zone) {
        if (mic != null && mic.isObject()) {
            bp.setMicS(str(mic.get("S")));
            bp.setMicSdd(str(mic.get("SDD")));
            bp.setMicI(str(mic.get("I")));
            bp.setMicR(str(mic.get("R")));
        }
        if (zone != null && zone.isObject()) {
            bp.setZoneS(str(zone.get("S")));
            bp.setZoneSdd(str(zone.get("SDD")));
            bp.setZoneI(str(zone.get("I")));
            bp.setZoneR(str(zone.get("R")));
        }
    }

    private String str(JsonNode n) {
        return (n != null && !n.isNull()) ? n.asText() : null;
    }

    /** 把标准断点写入图谱中对应菌-药关系 */
    private int updateGraph(List<ClsiBreakpoint> bps, String batchId) {
        int updated = 0;
        for (ClsiBreakpoint bp : bps) {
            for (String microbe : groupMicrobes(bp.getOrganismGroup())) {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("microbe", microbe);
                params.put("drug", bp.getDrug());
                params.put("stdS", bp.getMicS());
                params.put("stdSdd", bp.getMicSdd());
                params.put("stdI", bp.getMicI());
                params.put("stdR", bp.getMicR());
                params.put("stdDisc", bp.getDiscContent());
                params.put("stdGroup", bp.getOrganismGroup());
                params.put("stdBatch", batchId);
                neo4j.write(
                    "MATCH (m:Microbe {name: $microbe})-[r:SENSITIVITY_TO]->(d:Drug {name: $drug})\n"
                    + "SET r.std_s = $stdS, r.std_sdd = $stdSdd, r.std_i = $stdI, r.std_r = $stdR,\n"
                    + "    r.std_disc = $stdDisc, r.std_group = $stdGroup, r.std_batch = $stdBatch",
                    params);
                updated++;
            }
        }
        return updated;
    }

    /** CLSI 微生物组 → 图谱中的 Microbe 名称 */
    private List<String> groupMicrobes(String group) {
        if (group == null) return Collections.emptyList();
        if (group.contains("肠杆菌") || group.contains("Enterobacter"))
            return Arrays.asList("大肠埃希菌", "肺炎克雷伯菌");
        if (group.contains("不动杆菌") || group.contains("Acinetobacter"))
            return Collections.singletonList("鲍曼不动杆菌");
        if (group.contains("葡萄球菌") || group.contains("Staphylococcus"))
            return Arrays.asList("金黄色葡萄球菌", "表皮葡萄球菌", "溶血葡萄球菌");
        if (group.contains("肠球菌") || group.contains("Enterococcus"))
            return Arrays.asList("粪肠球菌", "屎肠球菌");
        if (group.contains("假单胞菌") || group.contains("Pseudomonas"))
            return Collections.singletonList("铜绿假单胞菌");
        return Collections.emptyList();
    }

    private String normalizeDrug(String name) {
        String s = name == null ? "" : name.trim();
        // 组合药分隔符统一（CLSI 用 '-'，报告用 '/'）
        s = s.replace('－', '/').replace('-', '/');
        if ("丁胺卡那".equals(s)) return "阿米卡星";
        if ("粘菌素".equals(s)) return "多黏菌素";
        if ("美罗培南".equals(s)) return "美洛培南";
        return s;
    }

    private String extractJson(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int fenceStart = s.indexOf("```");
        if (fenceStart >= 0) {
            int newline = s.indexOf('\n', fenceStart);
            int fenceEnd = s.indexOf("```", newline + 1);
            if (newline >= 0 && fenceEnd > newline) {
                s = s.substring(newline + 1, fenceEnd).trim();
            }
        }
        int brace = s.indexOf('{');
        int lastBrace = s.lastIndexOf('}');
        if (brace >= 0 && lastBrace > brace) {
            s = s.substring(brace, lastBrace + 1).trim();
        }
        return s;
    }
}
