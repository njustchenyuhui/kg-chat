package com.example.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * 图谱展示页关系
 */
public class GraphEdge {
    private String id;              // 唯一标识
    private String source;          // 起点节点 id
    private String target;          // 终点节点 id
    private String relation;        // 英文类型键
    private String displayRelation; // 中文显示名
    private Map<String, Object> properties;
    private boolean isNew;          // 本次导入新产生

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public String getRelation() { return relation; }
    public void setRelation(String relation) { this.relation = relation; }

    public String getDisplayRelation() { return displayRelation; }
    public void setDisplayRelation(String displayRelation) { this.displayRelation = displayRelation; }

    public Map<String, Object> getProperties() { return properties; }
    public void setProperties(Map<String, Object> properties) { this.properties = properties; }

    @JsonProperty("isNew")
    public boolean isNew() { return isNew; }
    public void setNew(boolean isNew) { this.isNew = isNew; }
}
