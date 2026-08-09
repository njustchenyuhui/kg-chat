package com.example.pipeline;

import com.example.client.Neo4jClient;
import com.example.graph.KgSchema;
import com.example.model.ExtractedTriple;
import com.example.model.MicroReport;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识图谱构建（20260806.md 任务4）：三元组 → 类型化节点/关系。
 * 节点统一带 name（检索）与 type（节点类型）属性；关系带 type（英文类型键）属性。
 * 节点/关系均记录 import_batch_id 与 source_record_id，用于图谱页"本次新产生"标记。
 */
@Component
public class KgImporter {

    private final Neo4jClient neo4j;

    public KgImporter(Neo4jClient neo4j) {
        this.neo4j = neo4j;
    }

    /**
     * 批量写入类型化三元组
     */
    public void importTriples(List<ExtractedTriple> triples, String batchId) {
        for (ExtractedTriple t : triples) {
            try {
                writeTriple(t, batchId);
            } catch (Exception ignored) {
                // 单个三元组失败不阻断整批导入
            }
        }
    }

    private void writeTriple(ExtractedTriple t, String batchId) {
        String headType = KgSchema.normalizeNodeType(t.getHeadType());
        String tailType = KgSchema.normalizeNodeType(t.getTailType());
        String relKey = KgSchema.normalizeRelation(t.getRelation());

        if (!KgSchema.NODE_TYPES.contains(headType) || !KgSchema.NODE_TYPES.contains(tailType)
                || relKey == null || !KgSchema.RELATION_DISPLAY.containsKey(relKey)) {
            return;
        }
        if (t.getHead() == null || t.getTail() == null
                || t.getHead().trim().isEmpty() || t.getTail().trim().isEmpty()) {
            return;
        }

        String hKey = KgSchema.keyProperty(headType);
        String tKey = KgSchema.keyProperty(tailType);
        String sourceRecordId = t.getSourceRecordId() != null ? t.getSourceRecordId() : "";

        Map<String, Object> relProps = t.getProperties() != null
            ? new LinkedHashMap<>(t.getProperties()) : new LinkedHashMap<>();

        String cypher = String.format(
            "MERGE (h:`%s` {`%s`: $head})\n"
            + "ON CREATE SET h.name = $head, h.type = $headType, h.import_batch_id = $batchId, "
            + "h.source_record_id = $sourceRecordId, h.created_at = datetime()\n"
            + "ON MATCH SET h.name = $head, h.type = $headType\n"
            + "MERGE (t:`%s` {`%s`: $tail})\n"
            + "ON CREATE SET t.name = $tail, t.type = $tailType, t.import_batch_id = $batchId, "
            + "t.source_record_id = $sourceRecordId, t.created_at = datetime()\n"
            + "ON MATCH SET t.name = $tail, t.type = $tailType\n"
            + "MERGE (h)-[r:`%s`]->(t)\n"
            + "ON CREATE SET r += $relProps, r.type = $relKey, r.import_batch_id = $batchId, "
            + "r.source_record_id = $sourceRecordId, r.extraction_confidence = $confidence\n"
            + "ON MATCH SET r += $relProps, r.type = $relKey",
            headType, hKey, tailType, tKey, relKey);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("head", t.getHead().trim());
        params.put("tail", t.getTail().trim());
        params.put("headType", headType);
        params.put("tailType", tailType);
        params.put("relProps", relProps);
        params.put("relKey", relKey);
        params.put("batchId", batchId);
        params.put("sourceRecordId", sourceRecordId);
        params.put("confidence", t.getExtractionConfidence());
        neo4j.write(cypher, params);
    }

    /** 保存报告节点（溯源用） */
    public void saveReport(MicroReport report, String reportId, String batchId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("source_type", report.getSourceType());
        props.put("specimen_id", report.getSpecimenId());
        props.put("specimen_type", report.getSpecimenType());
        props.put("department", report.getDepartment());
        props.put("microbe", report.getMicrobe());
        props.put("method", report.getMethod());
        props.put("report_date", report.getReportDate());
        props.put("raw_text", report.getRawText());

        String cypher = "MERGE (rpt:Report {report_id: $reportId})\n"
            + "ON CREATE SET rpt += $props, rpt.import_batch_id = $batchId, rpt.created_at = datetime()\n"
            + "ON MATCH SET rpt += $props";

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("reportId", reportId);
        params.put("props", props);
        params.put("batchId", batchId);
        neo4j.write(cypher, params);
    }
}
