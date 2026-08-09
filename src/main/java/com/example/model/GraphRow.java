package com.example.model;

import java.util.List;

/**
 * Neo4j HTTP API 单行查询结果。
 * columns / values / types 三个列表等长对齐：
 * types 取值 "node" / "relationship" / null（标量），
 * node 与 relationship 的 values 为其属性 Map。
 */
public class GraphRow {
    private final List<String> columns;
    private final List<Object> values;
    private final List<String> types;

    public GraphRow(List<String> columns, List<Object> values, List<String> types) {
        this.columns = columns;
        this.values = values;
        this.types = types;
    }

    public List<String> getColumns() { return columns; }
    public List<Object> getValues() { return values; }
    public List<String> getTypes() { return types; }
}
