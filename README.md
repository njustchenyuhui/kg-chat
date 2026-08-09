# 医学微生物检验教学系统

基于 **Spring Boot + LangChain4j + Neo4j + DeepSeek** 的知识图谱问答系统（医学微生物检验方向），兼容 **JDK 1.8**。

> 功能规划：`doc/20260806.md`（6 大模块）　设计规格：`C:\Users\chenyuhui\Desktop\课题20260513\专利\系统搭建\DESIGN.md`

## 核心功能

- **素材上传**：上传检验/药敏报告教学素材（图片、PDF、Word、txt）
- **文档解析**：解析为结构化检验报告 JSON（标本/微生物/药敏 S-I-R/MIC/鉴定方法…）
- **实体关系抽取**：抽取 Microbe / Drug / Method / Phenotype 等实体与药敏、鉴定等关系三元组
- **知识图谱构建**：类型化节点/关系写入 Neo4j（英文类型键 + 中文显示名 + 来源溯源）
- **图谱展示**：图谱可视化页面，按类型着色、过滤，标记最近一次导入"新产生"的节点与关系
- **Agent 智能对话**：LangChain4j AI Service 工具路由，基于图谱回答药敏/耐药等教学问题
- **Web 界面**：对话页 / 素材上传页 / 知识图谱页（SSE 流式输出 + 会话管理）

## 功能模块（20260806.md）

| 模块 | 说明 | 实现 |
|---|---|---|
| 1 素材上传 | 图片/PDF/Word/txt，标注来源类型 | `upload.html` + `POST /api/import` |
| 2 文档解析 | → 结构化检验报告 JSON（9 字段） | `ReportParser`（deepseek-chat / 视觉接口） |
| 3 实体关系抽取 | → 三元组（含置信度） | `TripleExtractor` |
| 4 图谱构建 | 类型化节点/关系 + 溯源 | `KgImporter` + `KgSchema` |
| 5 图谱展示 | 可视化 + 类型过滤 + 中文图例 | `graph.html` + `GET /api/graph` |
| 6 新增标记 | 高亮本次导入新产生的节点/关系 | `/api/graph` 的 `isNew` 字段 |

**图谱 Schema**：节点 `Microbe/Drug/Method/Phenotype/Disease/Reference`（均带 `name` 检索属性）；关系 `SENSITIVITY_TO`(对药物敏感性)、`DETECTED_BY`(可通过方法鉴定)、`PRODUCES_PHENOTYPE`(产生耐药表型)、`CAUSES_INFECTION`(感染引起)、`RECOMMENDED_TREATMENT`(推荐治疗)，中文名由 `KgSchema` 映射。

## 技术栈（JDK 8 兼容版）

| 层 | 技术 | 版本 | 说明 |
|---|---|---|---|
| 框架 | Spring Boot | 2.7.18 | 2.7.x 支持 Java 8（用 javax，与设计文档一致） |
| Agent | LangChain4j | 0.35.0 | 0.35.x 编译到 Java 8 字节码，无 java.net.http 依赖 |
| LLM 接入 | langchain4j-open-ai | 0.35.0 | 内部走 OkHttp，兼容 Java 8 |
| 图数据库 | Neo4j HTTP API | 5.26 | 远程实例仅暴露 HTTP API（Bolt 端口不通），通过 `POST /db/neo4j/tx/commit` 走 OkHttp |
| HTTP | OkHttp | 4.12.0 | Java 8 兼容 |
| PDF | PDFBox | 3.0.3 | PDF 渲染为图片 / 提取文字 |
| Word | Apache POI | 5.2.5 | .docx/.doc 文字提取 |

> 原设计（Spring Boot 3.3.5 / LangChain4j 0.36.2 / Driver 5.26）要求 Java 17，已按本机 JDK 1.8 环境降级。如需回退到 Java 17 栈，可对照恢复版本号并改回 `jakarta.annotation`。

## 本机环境

- **JDK 1.8**：`D:\JAVA\jdk`
- **Maven 3.5.3**：`D:\maven\apache-maven-3.5.3`
- **本地仓库**：`D:\maven_repo`

## 环境变量

> 密钥不写入仓库：`DEEPSEEK_API_KEY`、`NEO4J_PASSWORD` 需通过**环境变量**设置（非仓库字段），其余有默认值。

| 变量 | 说明 | 默认值 |
|---|---|---|
| `DEEPSEEK_API_KEY` | DeepSeek API 密钥（**必填**，运行前设置） | 无 |
| `NEO4J_HTTP_URL` | Neo4j HTTP API 地址（Bolt 端口未暴露，走 HTTP） | `application.yml` 中配置 |
| `NEO4J_USERNAME` | Neo4j 用户名 | `neo4j` |
| `NEO4J_PASSWORD` | Neo4j 密码（**必填**，运行前设置） | 无 |
| `DEEPSEEK_VISION_BASE_URL` | 视觉接口 base-url（图片解析用，DeepSeek 托管 API 不支持视觉） | 空（未配置时图片上传报清晰提示） |
| `DEEPSEEK_VISION_API_KEY` | 视觉接口 key | 空 |
| `DEEPSEEK_VISION_MODEL` | 视觉模型名（如 SiliconFlow 的 `deepseek-vl2`） | 空 |

## 构建与运行

```bat
:: 设置环境变量（临时）
set JAVA_HOME=D:\JAVA\jdk
set DEEPSEEK_API_KEY=sk-xxxx
set NEO4J_PASSWORD=password123

:: 用本机 Maven 构建（本地仓库 D:\maven_repo）
cd /d D:\GitHub\kg-rag-chat
D:\maven\apache-maven-3.5.3\bin\mvn.cmd -Dmaven.repo.local=D:\maven_repo clean compile
D:\maven\apache-maven-3.5.3\bin\mvn.cmd -Dmaven.repo.local=D:\maven_repo spring-boot:run

:: 或打包运行
D:\maven\apache-maven-3.5.3\bin\mvn.cmd -Dmaven.repo.local=D:\maven_repo clean package -DskipTests
java -jar target\kg-rag-chat-1.0.0.jar
```

> 也可用项目内置的 Maven Wrapper：`.\mvnw.cmd`（首次会下载 Maven 发行版）。

启动后访问：**http://localhost:8081/web/chat.html**（对话）｜ `/web/upload.html`（素材上传）｜ `/web/graph.html`（知识图谱）

## API

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/health` | 健康检查（Neo4j / DeepSeek 连接状态） |
| `POST` | `/api/chat` | 对话（SSE 流式），body: `{"message":"...","sessionId":"t1"}` |
| `POST` | `/api/import` | 上传素材导入知识图谱（multipart `file`，可选 `sourceType=检验报告/教材`；支持 pdf/图片/word/txt） |
| `GET` | `/api/graph` | 图谱节点+关系，含 `isNew`（最近导入新产生标记）与 `latestBatchId` |
| `GET` | `/api/graph/types` | 节点/关系类型定义 + 中文显示名 |
| `GET` | `/api/graph/reports` | 已导入报告列表 |

## 验证清单

| # | 验证项 | 操作 | 预期结果 |
|---|---|---|---|
| 1 | 编译通过 | `mvn clean compile` | BUILD SUCCESS |
| 2 | 启动成功 | `mvn spring-boot:run` | 日志输出 Neo4j + DeepSeek 连接状态 |
| 3 | 健康检查 | `GET /api/health` | `{"neo4j":"connected","deepseek":"connected"}` |
| 4 | 文档导入 | `POST /api/import` 上传 PDF | 返回节点数和关系数 |
| 5 | Neo4j 数据 | Neo4j Browser 查询 | 节点和关系正确写入 |
| 6 | 百科问答 | `POST /api/chat` | SSE 流式返回基于图谱的回答 |
| 7 | 学习计划 | 问「帮我制定学习计划」 | PlanTool 被调用 |
| 8 | 图谱无数据 | 查询不存在的内容 | 返回「未找到相关信息」 |
| 9 | Web 界面 | 打开 `http://localhost:8080/web/chat.html` | 完整对话测试 |

## 已知限制

- **图片解析依赖视觉接口**：DeepSeek 托管 API（api.deepseek.com）在请求 schema 层面即拒绝图片输入（实测所有模型名均 `unknown variant 'image_url'`，当前 key 仅开放 `deepseek-v4-flash/pro` 两个纯文本模型）。因此图片/拍照报告需在 `application.yml` 配置支持视觉的 OpenAI 兼容接口（`deepseek.vision-base-url / vision-api-key / vision-model`，如 SiliconFlow 的 `deepseek-vl2`）；未配置时图片上传返回明确提示。文字类文件（PDF/Word/txt）不受影响。
- Vision 解析若模型不支持 `response_format=json_object`，可移除该字段后依赖提示词约束输出。
- **Agent 流式工具调用**：DeepSeek 会在同一次响应中同时返回 `content` 与 `tool_calls`，而 langchain4j 0.35.0 的流式响应构建器在 `content` 非空时会丢弃 `tool_calls`，导致工具永不执行。因此 Agent 改用**非流式** `OpenAiChatModel` 驱动（`aiMessageFrom` 会正确合并 content + tool_calls），SSE 的"流式"效果由后端拿到完整回答后分块推送模拟（非逐 token 流式）。如需真流式，需升级 langchain4j 至 1.x 并配置 `accumulateToolCallId(false)`。
- **Neo4j 连接方式**：远程实例的 Bolt 端口（7687）未对外暴露，仅 HTTP API（7474 → HTTPS 443）可达，故 `Neo4jClient` 通过 `POST {http-url}/db/neo4j/tx/commit` 执行 Cypher，未使用 Bolt 驱动。
