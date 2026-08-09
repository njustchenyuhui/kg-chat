package com.example.model;

import java.util.ArrayList;
import java.util.List;

public class ImportResult {
    private String batchId;              // 本次导入批次 ID（溯源/新增标记用）
    private int nodeCount;               // 新增/更新的节点数
    private int relationCount;           // 新增/更新的关系数
    private int tripleCount;             // 抽取的三元组数
    private List<MicroReport> reports;   // 解析出的报告
    private List<String> errors = new ArrayList<>();
    private boolean success;

    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }

    public int getNodeCount() { return nodeCount; }
    public void setNodeCount(int nodeCount) { this.nodeCount = nodeCount; }

    public int getRelationCount() { return relationCount; }
    public void setRelationCount(int relationCount) { this.relationCount = relationCount; }

    public int getTripleCount() { return tripleCount; }
    public void setTripleCount(int tripleCount) { this.tripleCount = tripleCount; }

    public List<MicroReport> getReports() { return reports; }
    public void setReports(List<MicroReport> reports) { this.reports = reports; }

    public List<String> getErrors() { return errors; }
    public void setErrors(List<String> errors) { this.errors = errors; }

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }
}
