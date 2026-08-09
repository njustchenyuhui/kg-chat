package com.example.model;

import java.util.List;

/**
 * 微生物检验报告解析结果（20260806.md 任务2 输出字段）
 */
public class MicroReport {

    private String sourceType;          // 数据来源类型："检验报告" / "教材"
    private String specimenId;          // 标本编号
    private String specimenType;        // 标本类型（肺泡灌洗液 / 血液 / 尿液…）
    private String department;          // 送检科室（ICU / 呼吸科…）
    private String microbe;             // 检出的微生物名称
    private List<DrugSusceptibility> drugSusceptibility; // 药敏结果数组
    private String method;              // 鉴定方法
    private String reportDate;          // 报告日期
    private String rawText;             // 原始文本

    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }

    public String getSpecimenId() { return specimenId; }
    public void setSpecimenId(String specimenId) { this.specimenId = specimenId; }

    public String getSpecimenType() { return specimenType; }
    public void setSpecimenType(String specimenType) { this.specimenType = specimenType; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getMicrobe() { return microbe; }
    public void setMicrobe(String microbe) { this.microbe = microbe; }

    public List<DrugSusceptibility> getDrugSusceptibility() { return drugSusceptibility; }
    public void setDrugSusceptibility(List<DrugSusceptibility> drugSusceptibility) { this.drugSusceptibility = drugSusceptibility; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getReportDate() { return reportDate; }
    public void setReportDate(String reportDate) { this.reportDate = reportDate; }

    public String getRawText() { return rawText; }
    public void setRawText(String rawText) { this.rawText = rawText; }

    /** 药敏结果（drug / mic / interpretation） */
    public static class DrugSusceptibility {
        private String drug;
        private String mic;
        private String interpretation; // S（敏感）/ I（中介）/ R（耐药）

        public String getDrug() { return drug; }
        public void setDrug(String drug) { this.drug = drug; }

        public String getMic() { return mic; }
        public void setMic(String mic) { this.mic = mic; }

        public String getInterpretation() { return interpretation; }
        public void setInterpretation(String interpretation) { this.interpretation = interpretation; }
    }
}
