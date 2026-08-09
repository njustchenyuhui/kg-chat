package com.example.model;

/**
 * CLSI_M100 药敏试验标准断点（20260806 需求：解释性类别 + 最低抑菌浓度）。
 */
public class ClsiBreakpoint {

    private String organismGroup;  // 微生物组（肠杆菌科细菌…）
    private String tableNo;        // 表2A-1
    private String drug;           // 药物名
    private String discContent;    // 纸片含量（如 10μg）

    // MIC 断点（μg/ml）
    private String micS;    // 敏感 ≤
    private String micSdd;  // 剂量依赖性敏感
    private String micI;    // 中介
    private String micR;    // 耐药 ≥

    // 抑菌圈直径断点（mm），如有时
    private String zoneS;
    private String zoneSdd;
    private String zoneI;
    private String zoneR;

    public String getOrganismGroup() { return organismGroup; }
    public void setOrganismGroup(String organismGroup) { this.organismGroup = organismGroup; }

    public String getTableNo() { return tableNo; }
    public void setTableNo(String tableNo) { this.tableNo = tableNo; }

    public String getDrug() { return drug; }
    public void setDrug(String drug) { this.drug = drug; }

    public String getDiscContent() { return discContent; }
    public void setDiscContent(String discContent) { this.discContent = discContent; }

    public String getMicS() { return micS; }
    public void setMicS(String micS) { this.micS = micS; }

    public String getMicSdd() { return micSdd; }
    public void setMicSdd(String micSdd) { this.micSdd = micSdd; }

    public String getMicI() { return micI; }
    public void setMicI(String micI) { this.micI = micI; }

    public String getMicR() { return micR; }
    public void setMicR(String micR) { this.micR = micR; }

    public String getZoneS() { return zoneS; }
    public void setZoneS(String zoneS) { this.zoneS = zoneS; }

    public String getZoneSdd() { return zoneSdd; }
    public void setZoneSdd(String zoneSdd) { this.zoneSdd = zoneSdd; }

    public String getZoneI() { return zoneI; }
    public void setZoneI(String zoneI) { this.zoneI = zoneI; }

    public String getZoneR() { return zoneR; }
    public void setZoneR(String zoneR) { this.zoneR = zoneR; }
}
