# Agent · Skill · 本体 · 数据仓协同工程规范

> 适用范围：`api/ai-agent-service`、`api/ontology-service`、`api/data-warehouse` 及接入本体中枢的各业务微服务。
> 确立日期：2026-12-04（经 ADV-181 ~ ADV-186 工程实践固化）。

---

## 1. 总体架构与单向调用边界（DAG）

全平台遵循 **单向依赖有向无环图（DAG）**，严禁 `Agent ↔ Ontology` 循环调用：

```text
用户对话
  │
  ▼
enterprise-supervisor (SUPERVISOR)
  ├─ 意图澄清 / 易混校验 (CLARIFY) / 高危确认 (CONFIRM_REQUIRED)
  └─ DELEGATE ──► 领域专家 Agent (SPECIALIST)
                    └─ 按需加载 Skill (PUBLISHED SOP)
                         └─ 仅调用 5 个 ontology_* 运行时工具
                              │
                              ▼
                      ontology-service (唯一统一语义与安全网关)
                        ├─ 1. 校验 Redis 实时权限 (auth:permissions:{userId})
                        ├─ 2. 校验审批票据 (PENDING_APPROVAL -> 人工批准)
                        ├─ 3. 行级部门隔离 (admin-api /internal/org/user-scope) + 列级脱敏
                        └─ 4. 直连下游微服务执行:
                              ├─ data-warehouse (预览 / 分组聚合 / 数仓动作)
                              ├─ admin-api      (组织权限动作)
                              └─ kb-service     (知识资产动作)
```

---

## 2. Agent 编排规范（`ai_agent`）

1. **角色分层**：
   - `SUPERVISOR`（`enterprise-supervisor`）：仅负责指代消解、易混意图澄清（`CLARIFY` 至多 2 个业务候选 + 后端固定「其他」）、高危确认（`CONFIRM_REQUIRED`）与委派路由，不直接执行复杂业务查询。
   - `SPECIALIST`（如 `admin-ops-specialist`、`dw-data-specialist`、`kb-qa-specialist`、`monitor-triage-assistant`）：按领域隔离职责；新增业务领域须注册独立 Specialist 并同步更新 Supervisor `system_prompt` 委派规则。
2. **工具白名单（Ontology-Only）**：
   - 领域 Specialist 及其 Skill **只允许绑定 5 个本体运行时工具**：
     `ontology_resolve_context`、`ontology_list_actions`、`ontology_preview_objects`、`ontology_action_dry_run`、`ontology_action_dispatch`。
   - **严禁**在 `ai_agent_tool_rel` / `ai_skill_tool_rel` 直接绑定底层业务 REST 工具（`admin_*` / `dw_*` / `kb_*`），确保所有查询与写操作 100% 经过 `ontology-service` 鉴权与审计。
   - 子智能体允许调用 `READ` 工具及 `ontology_action_dispatch`（因 `ontology-service` 内部强制校验 `required_perm_code` 与 `require_approval`）。
3. **展示与安全红线**：
   - 面向用户输出必须使用中文业务名称与枚举标签，**严禁**输出雪花 ID、内部主键、连接配置或令牌。

---

## 3. Skill SOP 规范（`ai_skill`）

1. **生命周期**：Skill 仅在 `status = 'PUBLISHED'` 且 `visibility = 'TENANT'` 时对 Agent 解锁生效；草稿态不参与运行时调度。
2. **SOP 编写四要素**：
   - **适用场景**：明确触发的问题类型与关键词边界。
   - **标准步骤**：写清前置探索工具（如先 `dw_dataset_list` / `ontology_preview_objects` 拿标识，再 `ontology_resolve_context` / `dw_dataset_recommend` 拿维度，再 `dw_dataset_query` / `preview-objects` 执行）。
   - **参数契约**：明确关键字段格式（如 `filters`、`groups`、`metrics`、`orders`、`filterSpecs`）。
   - **护栏约束**：中/高危动作必须先 `ontology_action_dry_run`，遇 `PENDING_APPROVAL` 立即中止并回传 `approvalTicketId`。
3. **工具绑定对齐**：`ai_skill_tool_rel` 仅绑定本 Skill 实际用到的 `ontology_*` 工具，禁止冗余绑定直连业务接口。

---

## 4. Ontology 本体规范（`ont_class` / `ont_property` / `ont_relation` / `ont_data_binding` / `ont_action`）

1. **三层数据绑定红线**：
   - `ont_data_binding.source_service` 仅允许白名单服务（`data-warehouse` / `monitor-service` / `admin-api`）；绑定数仓时 `dataset_or_table` **必须**为 `ds:<datasetId>` 格式，且指向 ADS 层（`ads_ont_*` / `ads_obs_*`）。
   - 需按组织隔离的数据绑定必须配置 `row_scope_field`（如 `dept_id` 或 `tenant_id`）；含敏感列的数据绑定必须配置 `mask_rule_codes_json`。
2. **Action 直连与自包含契约**：
   - `TOOL` 类型 `ont_action` **必须**完整配置：`target_service`、`http_method`（`GET`/`POST`）、`endpoint_path`、`param_mapping_json`、`required_perm_code`、`require_approval`、`risk_level`、`requires_confirmation`、`required_slots`（易混动作补充 `confusable_with`）。
   - **执行原则**：`ontology-service` 直连 `target_service + endpoint_path` 执行并做漂移检测（`drift-check`），不经 `ai-agent-service` 中转；仅 `SKILL` 类型 SOP 动作派发至 `ai-agent-service`。
   - **防自提权红线**：严禁将任何审批通过/签发审批票据接口注册为 `ont_action` 或 `ai_tool_registry`。
3. **版本快照与漂移体检**：
   - 每次模型或三绑定变更后，必须执行 `POST /api/ontology/drift-check` 确认全部项为 `SYNCED`（`driftedCount = 0`），并调用 `POST /api/ontology/snapshots/publish` 发布语义版本快照（如 `v1.x.0-*`）。

---

## 5. 数据仓规范（`dw_datasource` / `dw_sync_task` / `dw_materialized_table` / `dw_dataset_*`）

1. **四层入仓链路**：
   `源库 MySQL` —(SeaTunnel CDC + `exclude_columns`)→ `Doris ODS (*_cdc_data)` —(定时物化 SQL)→ `Doris ADS (ads_ont_* / ads_obs_*)` —(数据集治理)→ `Ontology (ds:<datasetId>)`
2. **敏感列与凭据隔离**：
   - 数据源连接配置（`configuration`）严禁通过任何对话/工具输出。
   - CDC 任务必须通过 `exclude_columns` 剔除密码、TOTP 密钥、Token/盐、连接串、SQL 正文、异常栈与大文本载荷（例如 `password,totp_secret`、`configuration`、`token,token_hash,token_salt`、`refresh_sql`、`error_message`、`user_message,final_answer,messages_json`）。
3. **全量数据集 AI 智能三件套（强制）**：
   - 每个活跃数据集（`dw_dataset_table.deleted = 0`）**必须**同时维护：
     1. `dw_dataset_digest`：业务摘要、时间范围、更新频率、数据域；
     2. `dw_dataset_field_meta`：全字段中文名（`display_name`）、枚举字典（`enum_values`）、敏感标记（`is_sensitive`）、业务描述；
     3. `dw_dataset_recommend`：`recommended_filters`（推荐条件搜索字段）、`recommended_dimensions`（推荐 `GROUP BY` 分组维度）、`recommended_metrics`（推荐聚合指标）、`recommended_time_field`。
4. **多维查询能力对齐**：
   - `InternalOntologyController`（`/internal/ontology/dataset-intelligence` 与 `/internal/ontology/preview-objects`）与 `OntSemanticEngineService` 协同支持 `filterSpecs`（白名单操作符）、`groups`（含 `timeTrunc`）、`metrics`（`COUNT/SUM/AVG/MIN/MAX`）与 `orders`，同时强制下推 `rowScopeFilter` 行级过滤。

---

## 6. 变更落地检查清单（Checklist）

- [ ] 新增数据表/数据集：Doris DDL（`ops/doris/`） + Flyway（`api/data-warehouse`）+ 补齐 `digest` / `field_meta` / `recommend` + 同步 `DICTIONARY.md`。
- [ ] 新增本体类/动作：Flyway（`api/ontology-service`）配齐 `target_service` / `http_method` / `endpoint_path` / `required_perm_code` / `require_approval` + `drift-check` 全 `SYNCED` + 发布快照。
- [ ] 新增 Agent/Skill：Flyway（`api/ai-agent-service`）仅绑定 5 个 `ontology_*` 工具，同步更新 Supervisor 路由。
- [ ] 部署上线：先 `mvn package -DskipTests` 打出 `target/*.jar`，再 `docker compose up -d --build` 重建并核验 `healthy` 与在线实测。
