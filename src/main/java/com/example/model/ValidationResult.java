package com.example.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 内容校验结果。
 */
public class ValidationResult {
    private String answer;            // 最终回答（可能已修正）
    private boolean validated;        // 是否通过校验
    private boolean needsHuman;       // 是否需要人工咨询
    private List<String> partialMarks = new ArrayList<>(); // 部分一致（图谱为中介/混合）标记
    private List<String> issues = new ArrayList<>();       // 问题断言
    private List<String> corrections = new ArrayList<>();  // 修正后的正确内容

    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }

    public boolean isValidated() { return validated; }
    public void setValidated(boolean validated) { this.validated = validated; }

    public boolean isNeedsHuman() { return needsHuman; }
    public void setNeedsHuman(boolean needsHuman) { this.needsHuman = needsHuman; }

    public List<String> getPartialMarks() { return partialMarks; }
    public void setPartialMarks(List<String> partialMarks) { this.partialMarks = partialMarks; }

    public List<String> getIssues() { return issues; }
    public void setIssues(List<String> issues) { this.issues = issues; }

    public List<String> getCorrections() { return corrections; }
    public void setCorrections(List<String> corrections) { this.corrections = corrections; }
}
