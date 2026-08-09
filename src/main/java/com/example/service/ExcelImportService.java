package com.example.service;

import com.example.client.DeepSeekClient;
import com.example.model.ExtractedTriple;
import com.example.model.ImportResult;
import com.example.pipeline.ExcelTextDumper;
import com.example.pipeline.KgImporter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 药敏报告 Excel 导入。
 * LLM 按 doc/prompt/药敏报告解析_prompt.md 识别格式并输出【列模板】，
 * Java 用模板做确定性聚合（计数可靠，不遗漏药物）；模板抽取失败时用已知格式默认列。
 * 改 prompt.md 即可适配报告格式变化，无需改代码。
 */
@Service
public class ExcelImportService {

    private static final Logger log = LoggerFactory.getLogger(ExcelImportService.class);
    private static final DataFormatter FMT = new DataFormatter();

    private final KgImporter kgImporter;
    private final ExcelTextDumper dumper;
    private final PromptService promptService;
    private final DeepSeekClient deepSeek;
    private final ObjectMapper objectMapper;

    public ExcelImportService(KgImporter kgImporter, ExcelTextDumper dumper, PromptService promptService,
                              DeepSeekClient deepSeek, ObjectMapper objectMapper) {
        this.kgImporter = kgImporter;
        this.dumper = dumper;
        this.promptService = promptService;
        this.deepSeek = deepSeek;
        this.objectMapper = objectMapper;
    }

    public ImportResult importExcel(byte[] bytes, String filename) throws Exception {
        String batchId = UUID.randomUUID().toString();
        ImportResult result = new ImportResult();
        result.setBatchId(batchId);

        ColumnTemplate tmpl = null;
        try {
            tmpl = extractTemplate(bytes, filename);
            log.info("药敏报告模板抽取成功，药物数={}", tmpl != null && tmpl.drugs != null ? tmpl.drugs.size() : 0);
        } catch (Exception e) {
            log.warn("模板抽取失败，使用默认列（已知格式）: {}", e.getMessage());
        }

        List<ExtractedTriple> triples = aggregate(bytes, tmpl);
        kgImporter.importTriples(triples, batchId);

        Set<String> nodeNames = new LinkedHashSet<>();
        for (ExtractedTriple t : triples) {
            if (t.getHead() != null) nodeNames.add(t.getHead());
            if (t.getTail() != null) nodeNames.add(t.getTail());
        }
        result.setTripleCount(triples.size());
        result.setRelationCount(triples.size());
        result.setNodeCount(nodeNames.size());
        result.setSuccess(true);
        return result;
    }

    // ---- LLM 识别格式 → 列模板 ----

    private ColumnTemplate extractTemplate(byte[] bytes, String filename) throws Exception {
        String dump = dumper.dump(bytes, filename);
        String prompt = promptService.load("药敏报告解析_prompt.md");
        String result = deepSeek.chat(prompt, dump, 8000);
        return parseTemplate(result);
    }

    private ColumnTemplate parseTemplate(String raw) throws Exception {
        JsonNode root = objectMapper.readTree(extractJson(raw));
        ColumnTemplate tmpl = new ColumnTemplate();
        tmpl.microbeCol = colOf(root, "microbe_col");
        tmpl.specimenCol = colOf(root, "specimen_col");
        tmpl.departmentCol = colOf(root, "department_col");
        tmpl.diseaseCol = colOf(root, "disease_col");
        tmpl.phenotypeCol = colOf(root, "phenotype_col");
        tmpl.methodCol = colOf(root, "method_col");
        JsonNode dsr = root.get("data_start_row");
        tmpl.dataStartRow = (dsr != null && dsr.isNumber()) ? dsr.asInt() : 3;
        JsonNode drugs = root.get("drugs");
        if (drugs != null && drugs.isArray()) {
            for (JsonNode d : drugs) {
                String name = d.path("drug").asText("");
                if (name.isEmpty()) continue;
                TemplateDrug td = new TemplateDrug();
                td.drug = name.trim();
                td.zoneCol = colOf(d, "zone_col");
                td.micCol = colOf(d, "mic_col");
                td.resultCol = colOf(d, "result_col");
                tmpl.drugs.add(td);
            }
        }
        return tmpl;
    }

    private Integer colOf(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull() || v.asText("").isEmpty()) return null;
        return colIndex(v.asText().trim());
    }

    /** 列字母 → 0-based 索引：A=0, B=1, …, Z=25, AA=26 */
    private int colIndex(String letter) {
        int idx = 0;
        for (char c : letter.toUpperCase().toCharArray()) {
            idx = idx * 26 + (c - 'A' + 1);
        }
        return idx - 1;
    }

    /** 去掉 LLM 输出可能带的 ```json ... ``` 围栏，并直接提取 JSON 对象 */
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

    // ---- 确定性聚合（按模板列） ----

    private List<ExtractedTriple> aggregate(byte[] bytes, ColumnTemplate tmpl) throws Exception {
        ColumnTemplate t = tmpl != null ? tmpl : new ColumnTemplate(); // 空模板 → 用默认列
        Map<String, MicrobeAgg> microbeMap = new LinkedHashMap<>();

        try (Workbook wb = new HSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(0);
            if (header == null) throw new IllegalArgumentException("Excel 缺少表头行");

            // 药物列表：优先用模板，模板为空则从表头推导（每药3列）
            List<TemplateDrug> drugs;
            if (!t.drugs.isEmpty()) {
                drugs = t.drugs;
            } else {
                drugs = new ArrayList<>();
                for (Cell c : header) {
                    String name = cellString(c);
                    if (!name.trim().isEmpty()) {
                        TemplateDrug td = new TemplateDrug();
                        td.drug = normalizeDrug(name);
                        td.zoneCol = c.getColumnIndex();
                        td.micCol = c.getColumnIndex() + 1;
                        td.resultCol = c.getColumnIndex() + 2;
                        drugs.add(td);
                    }
                }
            }

            for (Row row : sheet) {
                int rn = row.getRowNum() + 1;
                if (rn < t.dataStartRow) continue;
                String microbeName = normalizeMicrobe(cellString(row, t.microbeCol != null ? t.microbeCol : 17));
                if (microbeName.isEmpty()) continue;
                MicrobeAgg agg = microbeMap.computeIfAbsent(microbeName, MicrobeAgg::new);
                agg.totalIsolates++;
                addCount(agg.specimens, cellString(row, t.specimenCol != null ? t.specimenCol : 4));
                addCount(agg.departments, cellString(row, t.departmentCol != null ? t.departmentCol : 13));
                addCount(agg.diseases, cellString(row, t.diseaseCol != null ? t.diseaseCol : 11));
                addCount(agg.phenotypes, cellString(row, t.phenotypeCol != null ? t.phenotypeCol : 19));
                addCount(agg.methods, cellString(row, t.methodCol != null ? t.methodCol : 1));
                for (TemplateDrug d : drugs) {
                    if (d.resultCol == null) continue;
                    agg.addDrugResult(d.drug, cellString(row, d.resultCol), d.micCol != null ? cellString(row, d.micCol) : "");
                }
            }
        }

        List<ExtractedTriple> triples = new ArrayList<>();
        for (MicrobeAgg agg : microbeMap.values()) {
            String microbe = agg.microbe;
            for (Map.Entry<String, DrugAgg> e : agg.drugs.entrySet()) {
                DrugAgg d = e.getValue();
                if (d.tested == 0) continue;
                d.finalizeMic();
                ExtractedTriple tr = triple(microbe, "Microbe", "对_药物_敏感性", e.getKey(), "Drug");
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("tested_count", d.tested);
                props.put("sensitive", d.s);
                props.put("intermediate", d.i);
                props.put("resistant", d.r);
                props.put("resistant_rate", Math.round(d.r * 1000.0 / d.tested) / 10.0);
                if (d.commonMic != null) props.put("mic_common", d.commonMic);
                tr.setProperties(props);
                tr.setExtractionConfidence(1.0);
                triples.add(tr);
            }
            for (Map.Entry<String, Integer> e : agg.specimens.entrySet())
                triples.add(tripleWithCount(microbe, "自样本检出", e.getKey(), "Specimen", e.getValue()));
            for (Map.Entry<String, Integer> e : topCounts(agg.departments, 10))
                triples.add(tripleWithCount(microbe, "在科室检出", e.getKey(), "Department", e.getValue()));
            for (Map.Entry<String, Integer> e : topCounts(agg.diseases, 10))
                triples.add(tripleWithCount(microbe, "感染_引起", e.getKey(), "Disease", e.getValue()));
            for (Map.Entry<String, Integer> e : agg.phenotypes.entrySet()) {
                ExtractedTriple tr = triple(microbe, "Microbe", "产生_耐药表型", e.getKey(), "Phenotype");
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("case_count", e.getValue());
                props.put("prevalence", Math.round(e.getValue() * 1000.0 / agg.totalIsolates) / 10.0);
                tr.setProperties(props);
                tr.setExtractionConfidence(1.0);
                triples.add(tr);
            }
            for (Map.Entry<String, Integer> e : agg.methods.entrySet())
                triples.add(tripleWithCount(microbe, "可通过_方法_鉴定", e.getKey(), "Method", e.getValue()));
        }
        return triples;
    }

    private ExtractedTriple tripleWithCount(String head, String rel, String tail, String tailType, int count) {
        ExtractedTriple t = triple(head, "Microbe", rel, tail, tailType);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("case_count", count);
        t.setProperties(props);
        t.setExtractionConfidence(1.0);
        return t;
    }

    private ExtractedTriple triple(String head, String headType, String rel, String tail, String tailType) {
        ExtractedTriple t = new ExtractedTriple();
        t.setHead(head);
        t.setHeadType(headType);
        t.setRelation(rel);
        t.setTail(tail);
        t.setTailType(tailType);
        return t;
    }

    private void addCount(Map<String, Integer> map, String key) {
        if (key == null || key.trim().isEmpty()) return;
        map.merge(key.trim(), 1, Integer::sum);
    }

    private List<Map.Entry<String, Integer>> topCounts(Map<String, Integer> map, int n) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(map.entrySet());
        list.sort((a, b) -> b.getValue().compareTo(a.getValue()));
        return list.subList(0, Math.min(n, list.size()));
    }

    private String normalizeMicrobe(String name) {
        if (name == null) return "";
        String s = name.trim();
        if (s.isEmpty()) return "";
        if (s.contains("肺炎克雷伯菌")) return "肺炎克雷伯菌";
        return s;
    }

    private String normalizeDrug(String name) {
        String s = name.trim();
        int b = s.indexOf('[');
        if (b > 0) s = s.substring(0, b).trim();
        if ("丁胺卡那".equals(s)) return "阿米卡星";
        if ("粘菌素".equals(s)) return "多黏菌素";
        return s;
    }

    private String cellString(Row row, int col) {
        if (row == null) return "";
        Cell c = row.getCell(col);
        return c == null ? "" : FMT.formatCellValue(c).trim();
    }

    private String cellString(Cell c) {
        return c == null ? "" : FMT.formatCellValue(c).trim();
    }

    // ---- 模板与聚合结构 ----

    private static class TemplateDrug {
        String drug;
        Integer zoneCol, micCol, resultCol;
    }

    private static class ColumnTemplate {
        Integer microbeCol, specimenCol, departmentCol, diseaseCol, phenotypeCol, methodCol;
        int dataStartRow = 3;
        List<TemplateDrug> drugs = new ArrayList<>();
    }

    private static class DrugAgg {
        int tested, s, r, i;
        final Map<String, Integer> micCount = new LinkedHashMap<>();
        String commonMic;
        void addResult(String result, String mic) {
            String key = resultToKey(result);
            if (key == null) return;
            tested++;
            if ("S".equals(key)) s++; else if ("R".equals(key)) r++; else if ("I".equals(key)) i++;
            if (mic != null && !mic.isEmpty()) micCount.merge(mic, 1, Integer::sum);
        }
        void finalizeMic() {
            int best = 0;
            for (Map.Entry<String, Integer> e : micCount.entrySet()) {
                if (e.getValue() > best) { best = e.getValue(); commonMic = e.getKey(); }
            }
        }
    }

    private static String resultToKey(String result) {
        if (result == null) return null;
        String s = result.trim();
        if (s.isEmpty()) return null;
        if (s.contains("敏")) return "S";
        if (s.contains("耐")) return "R";
        if (s.contains("介")) return "I";
        return null;
    }

    private static class MicrobeAgg {
        final String microbe;
        int totalIsolates;
        final Map<String, DrugAgg> drugs = new LinkedHashMap<>();
        final Map<String, Integer> specimens = new LinkedHashMap<>();
        final Map<String, Integer> departments = new LinkedHashMap<>();
        final Map<String, Integer> diseases = new LinkedHashMap<>();
        final Map<String, Integer> phenotypes = new LinkedHashMap<>();
        final Map<String, Integer> methods = new LinkedHashMap<>();
        MicrobeAgg(String microbe) { this.microbe = microbe; }
        void addDrugResult(String drug, String result, String mic) {
            drugs.computeIfAbsent(drug, k -> new DrugAgg()).addResult(result, mic);
        }
    }
}
