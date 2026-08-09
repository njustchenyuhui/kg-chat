package com.example.graph;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 微生物知识图谱 Schema（20260806.md 任务4）。
 * 节点用英文类型名（Microbe/Drug/...），关系用英文类型键，
 * 中文显示名通过映射表提供。
 */
public final class KgSchema {

    private KgSchema() {}

    /** 支持的节点类型 */
    public static final List<String> NODE_TYPES = Arrays.asList(
        "Microbe", "Drug", "Method", "Phenotype", "Disease",
        "Specimen", "Department", "Reference");

    /** 节点类型 → 中文显示名 */
    public static final Map<String, String> NODE_TYPE_DISPLAY = unmodifiable(
        "Microbe", "微生物", "Drug", "抗菌药物", "Method", "检验方法",
        "Phenotype", "耐药表型", "Disease", "疾病", "Specimen", "样本类型",
        "Department", "科室", "Reference", "参考来源");

    /** 节点类型 → MERGE 键属性（节点统一还有 name 属性用于全文检索） */
    public static final Map<String, String> NODE_KEY_PROPERTY = unmodifiable(
        "Microbe", "standard_name", "Drug", "generic_name",
        "Method", "name", "Phenotype", "name", "Disease", "name",
        "Specimen", "name", "Department", "name", "Reference", "name");

    /** 中文/别名 → 英文节点类型 */
    public static final Map<String, String> NODE_TYPE_NORMALIZE = unmodifiable(
        "Microbe", "Microbe", "微生物", "Microbe", "细菌", "Microbe",
        "Drug", "Drug", "抗菌药物", "Drug", "药物", "Drug",
        "Method", "Method", "检验方法", "Method", "方法", "Method",
        "Phenotype", "Phenotype", "耐药表型", "Phenotype", "表型", "Phenotype",
        "Disease", "Disease", "疾病", "Disease",
        "Specimen", "Specimen", "样本类型", "Specimen", "标本", "Specimen",
        "Department", "Department", "科室", "Department", "申请科室", "Department",
        "Reference", "Reference", "参考来源", "Reference", "来源", "Reference");

    /** 关系英文类型键 → 中文显示名 */
    public static final Map<String, String> RELATION_DISPLAY = unmodifiable(
        "SENSITIVITY_TO", "对药物敏感性",
        "DETECTED_BY", "可通过方法鉴定",
        "PRODUCES_PHENOTYPE", "产生耐药表型",
        "CAUSES_INFECTION", "感染引起",
        "ISOLATED_FROM", "自样本检出",
        "REPORTED_IN", "在科室检出",
        "RECOMMENDED_TREATMENT", "推荐治疗");

    /** 任务3/4 中文关系名 → 英文类型键 */
    public static final Map<String, String> RELATION_NAME_TO_KEY = unmodifiable(
        "对_药物_敏感性", "SENSITIVITY_TO",
        "对药物敏感性", "SENSITIVITY_TO",
        "可通过_方法_鉴定", "DETECTED_BY",
        "可通过方法鉴定", "DETECTED_BY",
        "产生_耐药表型", "PRODUCES_PHENOTYPE",
        "产生耐药表型", "PRODUCES_PHENOTYPE",
        "感染_引起", "CAUSES_INFECTION",
        "感染引起", "CAUSES_INFECTION",
        "自样本检出", "ISOLATED_FROM",
        "从样本检出", "ISOLATED_FROM",
        "在科室检出", "REPORTED_IN",
        "在科室送检", "REPORTED_IN",
        "推荐_治疗", "RECOMMENDED_TREATMENT",
        "推荐治疗", "RECOMMENDED_TREATMENT");

    /** 规范化关系名 → 英文类型键；未知关系回退为 SENSITIVITY_TO 名称原样 */
    public static String normalizeRelation(String raw) {
        if (raw == null) return null;
        String key = RELATION_NAME_TO_KEY.get(raw.trim());
        if (key != null) return key;
        // 已是英文键则直接返回
        if (RELATION_DISPLAY.containsKey(raw.trim())) return raw.trim();
        return raw.trim();
    }

    /** 规范化节点类型（中文 → 英文） */
    public static String normalizeNodeType(String raw) {
        if (raw == null) return null;
        String k = NODE_TYPE_NORMALIZE.get(raw.trim());
        return k != null ? k : raw.trim();
    }

    /** 获取节点类型的 MERGE 键属性 */
    public static String keyProperty(String nodeType) {
        String kp = NODE_KEY_PROPERTY.get(nodeType);
        return kp != null ? kp : "name";
    }

    /** 节点类型中文名 */
    public static String nodeTypeDisplay(String nodeType) {
        String d = NODE_TYPE_DISPLAY.get(nodeType);
        return d != null ? d : nodeType;
    }

    /** 关系类型中文名 */
    public static String relationDisplay(String relationKey) {
        String d = RELATION_DISPLAY.get(relationKey);
        return d != null ? d : relationKey;
    }

    private static Map<String, String> unmodifiable(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return Collections.unmodifiableMap(m);
    }
}
