package com.example.model;

import java.util.Map;

/**
 * 实体关系抽取结果三元组（20260806.md 任务3）
 */
public class ExtractedTriple {

    private String head;            // 头实体名称
    private String headType;        // Microbe / Drug / Method / Phenotype / Disease / Reference
    private String relation;        // 关系（中文名或英文键，导入时统一映射为英文类型键）
    private String tail;            // 尾实体名称
    private String tailType;
    private Map<String, Object> properties; // 关系属性（result/mic/confidence…）
    private String sourceRecordId;  // 来源记录
    private double extractionConfidence;

    public String getHead() { return head; }
    public void setHead(String head) { this.head = head; }

    public String getHeadType() { return headType; }
    public void setHeadType(String headType) { this.headType = headType; }

    public String getRelation() { return relation; }
    public void setRelation(String relation) { this.relation = relation; }

    public String getTail() { return tail; }
    public void setTail(String tail) { this.tail = tail; }

    public String getTailType() { return tailType; }
    public void setTailType(String tailType) { this.tailType = tailType; }

    public Map<String, Object> getProperties() { return properties; }
    public void setProperties(Map<String, Object> properties) { this.properties = properties; }

    public String getSourceRecordId() { return sourceRecordId; }
    public void setSourceRecordId(String sourceRecordId) { this.sourceRecordId = sourceRecordId; }

    public double getExtractionConfidence() { return extractionConfidence; }
    public void setExtractionConfidence(double extractionConfidence) { this.extractionConfidence = extractionConfidence; }
}
