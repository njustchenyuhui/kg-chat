package com.example.model;

import java.util.List;

public class GraphResult {
    private List<EntityNode> nodes;
    private List<RelationEdge> relations;
    private boolean isEmpty;  // 是否查询到数据

    public static GraphResult empty() {
        GraphResult r = new GraphResult();
        r.setEmpty(true);
        return r;
    }

    public List<EntityNode> getNodes() { return nodes; }
    public void setNodes(List<EntityNode> nodes) { this.nodes = nodes; }

    public List<RelationEdge> getRelations() { return relations; }
    public void setRelations(List<RelationEdge> relations) { this.relations = relations; }

    public boolean isEmpty() { return isEmpty; }
    public void setEmpty(boolean empty) { isEmpty = empty; }
}
