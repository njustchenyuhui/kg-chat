package com.example.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * 图谱展示页节点
 */
public class GraphNode {
    private String id;              // 唯一标识（type::name）
    private String label;           // 显示名称
    private String type;            // Microbe / Drug / ...
    private String typeDisplay;     // 中文类型名
    private Map<String, Object> properties;
    private boolean isNew;          // 本次导入新产生

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getTypeDisplay() { return typeDisplay; }
    public void setTypeDisplay(String typeDisplay) { this.typeDisplay = typeDisplay; }

    public Map<String, Object> getProperties() { return properties; }
    public void setProperties(Map<String, Object> properties) { this.properties = properties; }

    @JsonProperty("isNew")
    public boolean isNew() { return isNew; }
    public void setNew(boolean isNew) { this.isNew = isNew; }
}
