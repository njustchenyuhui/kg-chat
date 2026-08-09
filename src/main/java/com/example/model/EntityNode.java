package com.example.model;

import java.util.Map;

public class EntityNode {
    private String uuid;
    private String name;
    private String type;       // Person/Organization/Place/Event/Concept/Skill
    private String source;
    private Map<String, Object> properties;

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Map<String, Object> getProperties() { return properties; }
    public void setProperties(Map<String, Object> properties) { this.properties = properties; }
}
