# 药敏报告解析 Prompt

> 用途：把上传的**药敏报告**（Excel，格式与「大肠埃希菌.xls / 肺炎克雷伯菌.xls」一致）解析为结构化数据，并聚合成可写入知识图谱的「微生物-药物 药敏关系」。
> **改本文件即可适配报告格式变化，无需改代码。** 系统运行时会把本文件内容作为解析指令注入 LLM。

---

## 1. 输入格式（已支持的药敏报告 Excel）

**文件组织**：每个文件 = 一个菌种的全部临床分离株。

**双行表头**：
- **第 1 行**：药物名，每个药物占 3 列（合并单元格），格式 `药物中文名[缩写]`，例：`丁胺卡那[an]`、`头孢他啶[CAZ]`。
- **第 2 行**：列说明：
  - **元数据列（B–V）**：

    | 列 | 含义 | 列 | 含义 |
    |---|---|---|---|
    | B | 报告单元（鉴定方法/仪器，如 VITEK） | K | 病人类型（门诊/住院） |
    | C | 样本日期 | L | 临床诊断 |
    | D | 样本编号 | M | 收费类别 |
    | E | 样本类型（尿液/痰液/血液/腹水…） | N | 申请科室 |
    | F | 加急标志 | O | 病人病区 |
    | G | 条码号 | P | 床号 |
    | H | 病人号 | Q | 报告时间 |
    | I | 性别 | R | **细菌名称**（菌种） |
    | J | 年龄 | S | 菌落计数 |
    |   |   | T | **耐药机制**（如 CREC/CRKP/CRAB） |
    |   |   | U | 送检目的 |
    |   |   | V | 检验结果 |

  - **药物列（W 起）**：每药 3 列，依次为 `抑菌圈直径 | 最低抑菌浓度(MIC) | 药敏结果(S/I/R)`。

- **第 3 行起**：数据行，每行 = 一株分离株。

**药敏结果取值**：`敏感`=S，`中介`=I，`耐药`=R；MIC 值格式如 `<=2.0`、`0.5`、`>=32`、`<=0.25`。

---

## 2. 输出 Schema（列模板）

**LLM 不负责计数聚合**（由程序确定性完成），只负责识别格式并输出「列模板」：

```json
{
  "microbe_col": "R",
  "specimen_col": "E",
  "department_col": "N",
  "disease_col": "L",
  "phenotype_col": "T",
  "method_col": "B",
  "data_start_row": 3,
  "drugs": [
    {"drug": "阿米卡星", "zone_col": "W", "mic_col": "X", "result_col": "Y"}
  ]
}
```

- `*_col`：对应含义的**列字母**（见上文元数据列表）；某列不存在时填 `null`。
- `data_start_row`：数据开始行号（跳过表头行），从 1 计。
- `drugs`：每个药物一组，`drug` 为**规范化后的药物名**（去掉 `[缩写]`；`丁胺卡那`→`阿米卡星`、`粘菌素`→`多黏菌素`），`zone_col/mic_col/result_col` 为该药三列（抑菌圈/MIC/药敏结果）的列字母；缺某列填 `null`。
- **列字母**：`A=0, B=1, …, Z=25, AA=26…`。

## 3. 抽取规则（LLM 判断格式时遵循）

1. **microbe**：定位「细菌名称」列（R 列或等价），统一规范菌名（`肺炎克雷伯菌肺炎亚种`→`肺炎克雷伯菌`）。
2. **药物列**：从第 1 行药物表头识别每个药物占用的三列（合并单元格 = 一个药物的 3 列：抑菌圈直径/MIC/药敏结果）。**以表头语义为准，不写死列号**。
3. **药敏结果取值**：`敏感`=S，`中介`=I，`耐药`=R。
4. **标本/科室/诊断/表型/方法**：E/N/L/T/B 列（或语义等价列）。
5. **隐私**：病人号、条码号、床号等身份字段一律不纳入模板。
6. 输出只含模板 JSON，不要解释文字。

## 4. 程序聚合（Java 按模板执行）

程序拿到模板后，对每个数据行：
- 读取 microbe/specimen/department/disease/phenotype/method 列值。
- 对每个药物读取 result（药敏结果）与 mic，按 菌种×药物 累计 S/I/R → `tested_count/sensitive/intermediate/resistant/resistant_rate/mic_common`。
- 按 菌种 统计 标本/科室/诊断/表型/方法 的 `case_count`（科室、诊断各取前 10）。

## 5. 关系映射（写入图谱时）

| 聚合结果 | 图谱关系 |
|---|---|
| drug_susceptibility | `Microbe -[SENSITIVITY_TO]-> Drug`，属性 = 统计（tested_count/sensitive/intermediate/resistant/resistant_rate/mic_common） |
| specimens | `Microbe -[ISOLATED_FROM]-> Specimen`，属性 case_count |
| departments | `Microbe -[REPORTED_IN]-> Department`，属性 case_count |
| diseases | `Microbe -[CAUSES_INFECTION]-> Disease`，属性 case_count |
| phenotypes | `Microbe -[PRODUCES_PHENOTYPE]-> Phenotype`，属性 case_count/prevalence |
| methods | `Microbe -[DETECTED_BY]-> Method`，属性 case_count |
