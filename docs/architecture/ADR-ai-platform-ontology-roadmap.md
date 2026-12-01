# ADR: 企业智能中枢 AI 架构演进与边界收口路线图

- **状态**：APPROVED（第一阶段边界收口落地中）
- **责任角色**：`solution_architect`
- **日期**：2026-11-30
- **关联范围**：`api/ai-gateway-service`、`api/kb-service`、`gateway/admin-gateway`、`web/apps/kb`

---

## 1. 背景与目标

`ai-demo-v2` 面向「企业智能中枢（Enterprise Intelligence Hub）」建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力。随着模型网关与知识库功能快速演进，前端「AI 模型配置」暂挂于知识库菜单下，空间级 RAG 参数与网关平台能力边界尚未显式收口，且 `ontology` 模块后续需具备独立升格为 `ontology-service`（企业数字孪生与行动语义层）的能力。

本 ADR 确立**四层演进蓝图**与**第一步边界收口**方案（本阶段不新增独立微服务）。

---

## 2. 四层演进架构与模块边界

| 层次 / 服务 | 核心职责 | 严禁越界 |
|---|---|---|
| **1. `ai-gateway-service`（平台级 AI 设置与统一网关）** | 模型与供应商管理（LLM / Embedding / Rerank / OCR）、API Key AES 加密落库与脱敏回显、连通性测试、全局输入/输出安全护栏（`GuardrailService`）、租户 QPS/日 Token 配额（`TenantQuotaService`）与调用审计（`ai_usage_log`）。 | 不感知业务知识空间、文档切片或本体语义。 |
| **2. `kb-service`（知识库资产 + RAG 核心服务）** | 知识空间（`kb_base`）、分类、文档、审批、全景洞察、LLM Wiki、空间级 RAG 策略（切块大小/重叠度、TopK、RRF 权重、Rerank 开关/阈值、关联模型逻辑别名）、多路混合检索与命中调试（`POST /api/kb/retrieval/debug`）。 | 严禁存储任何明文/密文 API Key；模型调用一律经 `ai-gateway-service` 逻辑别名路由。 |
| **3. `kb-service/ontology`（本体子域，准独立包）** | `ont_class` / `ont_property` / `ont_relation` 建模与审批；当前暂留 `kb-service`，按独立包 `com.aidemo.api.kb.ontology..` 与独立表 `ont_*` 治理，为未来抽离为 `ontology-service` 并扩展 `OntDataBinding` / `OntAction` 预留零耦合边界。 | **ArchUnit 强制红线**：严禁 `..ontology..` 反向依赖 `..base..`、`..ingestion..`、`..retrieval..`、`..chat..`、`..insights..`、`..wiki..`（仅允许依赖 `..kb.common..`）。 |
| **4. 未来 `ai-agent-service`（智能体执行层，契约预留）** | 编排多步推理与业务 Tool 调用。 | 所有业务 Tool 接口必须强制透传 `tenant_id` 与 `acl_roles`，最终权限取 **`用户权限 ∩ 工具白名单`** 交集，禁止提权越界。 |

---

## 3. 本阶段增量接口与库表最小变更清单

### 3.1 `api/ai-gateway-service`（`/api/ai-gateway/**`）
- `POST /api/ai-gateway/models/{id}/test`：使用加密解密后的配置向目标模型发起最小探活/连通性测试，返回 `{ reachable, latencyMs, message }`（绝不回传明文 Key）。
- `GET /api/ai-gateway/guardrail` & `POST /api/ai-gateway/guardrail/update`：读取与更新租户安全护栏规则状态（越狱拦截、输出敏感信息脱敏、自定义违禁词开关/词表）。
- `GET /api/ai-gateway/quota/overview` & `POST /api/ai-gateway/quota/update`：租户 QPS / 每日 Token 配额配置与近期 Token 消耗统计概览。
- 统一补齐 `@OperationLog` 审计注解与 `logback-spring.xml` 运行日志。

### 3.2 `api/kb-service`（`/api/kb/**`）
- Flyway `V9__kb_base_rag_config.sql`：在 `kb_base` 表增量增加空间级 RAG 配置字段（`rag_chunk_size`, `rag_chunk_overlap`, `rag_top_k`, `rag_vector_weight`, `rag_bm25_weight`, `rag_rerank_enabled`, `rag_rerank_threshold`, `rag_model_logic_code`），同步更新 `DICTIONARY.md` 与 `db-er.drawio`。
- `POST /api/kb/retrieval/debug`：RAG 检索命中调试接口（校验 `tenant_id` + `OrgScopeService` 可见空间；支持临时覆盖 `topK`、`rerankEnabled`、`rerankThreshold` 参数；返回各路召回分、RRF 融合分、Rerank 分及命中切片原文；ES/Milvus/Neo4j 离线时自动降级走 MySQL 关键词检索兜底，绝不抛 500）。
- `OntologyBoundaryArchTest`：ArchUnit 守卫测试，锁死 `..ontology..` 零耦合边界。

### 3.3 前端菜单分家（`web/apps/kb` + `ops/mysql/init/10-ai-settings-menu-seed.sql`）
- 一级菜单 **「AI 设置」**：包含 **模型管理（`/ai-settings/models`）**、**护栏与配额（`/ai-settings/guardrails`）**，权限码独立为 `ai:model:view/edit`、`ai:guardrail:view/edit`（兼容保留旧 `/kb/ai-models` 重定向）。
- 一级菜单 **「知识库」**：移除旧 `AI 模型配置`，保留知识空间（含 RAG 参数配置抽屉）、文档管理、审批中心、知识全景洞察、LLM Wiki 管理，新增 **RAG 检索调试（`/kb/rag-debug`）**；2026-12-01 起本体建模菜单收口至企业本体中枢 `/ontology`。


---

## 4. Step 3A 终态边界定稿：`api/ontology-service` 独立建服与三绑定契约

> 更新时间：2026-11-30 | 端口：`8095`（因 `8094` 已由 `ai-agent-service` 占用，容器与本地调试使用 `8095` / `19096`）| 路由前缀：`/api/ontology/**` | Flyway 历史表：`flyway_schema_history_ontology_service`

### 4.1 跨服务终态边界

| 服务 | 终态职责 | 与 `ontology-service` 协作契约 |
|---|---|---|
| **`ontology-service`（企业数字孪生与行动语义中枢）** | 管理本体概念类（`ont_class`）、属性与指标口径（`ont_property`）、关系（`ont_relation`）、数据绑定（`ont_data_binding`）、知识绑定（`ont_knowledge_binding`）、行动绑定（`ont_action`）与版本快照（`ont_version_snapshot`）；维护同义词与公共基线。 | 唯一本体写源；对外暴露 `/api/ontology/**` 与内部只读查询契约；所有业务接口统一 `POST` + JSON Body，强制透传 `X-Tenant-Id` / `X-User-Id` / HMAC 签名。 |
| **`kb-service`（知识底座）** | 专注知识空间、文档、切片、Wiki、RAG 检索与评测。 | 移除本地本体 CRUD 实现，保留轻量 `OntologyClient` 调用 `ontology-service`（如概念树查询、知识绑定溯源）；兼容网关路由平滑切换。 |
| **`data-warehouse`（数据治理与数仓）** | 管物理表、数据集、同步任务与脱敏规则。 | `ontology-service` 通过 `ont_data_binding` 登记物理表/数据集映射、主键/展示字段、行级隔离字段（`row_scope_field`）与脱敏规则码（`mask_rule_codes_json`），不反向侵入数仓执行引擎。 |
| **`ai-agent-service`（多 Agent 编排）** | 规划、渐进式 Skill 加载与工具调度。 | 通过 `ontology-service` 查询本体概念、指标口径与 `ont_action`（映射至 `TOOL` / `SKILL`），严格继承 `required_perm_code` 与 `require_approval` 护栏。 |
