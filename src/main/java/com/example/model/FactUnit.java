package com.example.model;

/**
 * 最小事实单元：主语 + 谓语 + 宾语 + 断言方向。
 * direction: "positive"（正向断言：敏感/存在/低耐药） / "negative"（负向断言：耐药/否定/高耐药）
 */
public class FactUnit {
    private String subject;    // 主语实体
    private String predicate;  // 谓语
    private String object;     // 宾语实体（如药物名）；无实体宾语时为 null
    private String value;      // 数值（如耐药率 25.5），无数值时为 null
    private String direction;  // positive / negative
    private String claimText;  // 原文断言

    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    public String getPredicate() { return predicate; }
    public void setPredicate(String predicate) { this.predicate = predicate; }

    public String getObject() { return object; }
    public void setObject(String object) { this.object = object; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }

    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }

    public String getClaimText() { return claimText; }
    public void setClaimText(String claimText) { this.claimText = claimText; }
}
