---
trigger: model_decision
description: 当任务涉及 AI Agent 编排、Skill SOP 编写、Ontology 本体建模/三绑定/Action 分派或四域协同集成时触发；Use for Agent, Skill, Ontology, and Data-Warehouse integration tasks.
---

# Agent · Skill · 本体 · 数据仓协同规范入口

涉及多 Agent 编排、Skill 定义、Ontology 本体建模与动作分派、或数仓元数据/数据集接入 AI 时，必须遵守以下总则与红线。

@[Agent-Skill-本体-数据仓协同规范](../../docs/standards/architecture/ontology-agent-skill-integration.md)

## 强制红线摘要

1. **Ontology-Only 工具收口**：领域 Specialist Agent 与 Skill **严禁**直接绑定底层业务微服务 REST 工具（`admin_*` / `dw_*` / `kb_*`），必须统一绑定 5 个 `ontology_*` 运行时工具（`ontology_resolve_context` / `ontology_list_actions` / `ontology_preview_objects` / `ontology_action_dry_run` / `ontology_action_dispatch`），由 `ontology-service` 统一完成 RBAC 鉴权、行级组织隔离、列级脱敏与审批票据门禁。
2. **单向 DAG 解耦（禁循环依赖）**：`TOOL` 类型 `ont_action` 必须在自身记录中声明 `(target_service, http_method, endpoint_path)`，由 `ontology-service` 直连下游业务微服务执行并完成漂移校验，严禁回跳 `ai-agent-service` 中转；`ai_tool_registry` 仅保留 `ontology_*` 入口（及暂未本体化的监控工具）。
3. **高危动作防自提权与 HITL**：严禁将任何审批通过/签发审批票据接口注册进 `ai_tool_registry` 或 `ont_action`；`require_approval = 1` 的写操作必须经 `dry-run` 预演并在确认后 `dispatch`，遇 `PENDING_APPROVAL` 立即中止并交由人工审批。
4. **数仓三层绑定与智能元数据**：Ontology 仅允许通过 `ds:<datasetId>` 绑定已完成分类归档与 `digest / field_meta / recommend` 治理的 ADS 物化表，严禁直连 `cdc_*` 贴源表。
5. **Semantic Layer 与 Ontology 横向轻耦合边界**：严禁将分析型指标定义、MQL 编译或聚合计算塞入 `ontology-service`；`data-warehouse` 语义层仅通过可选字段 `ontology_object_code` 与只读拉取 `OntRelation`（导入 `sem_relation` 默认 `status='DISABLED'`，人工补全 `cardinality` 与 `join_keys_json` 后激活）建立轻量对齐，支撑「指标发现 → 明细下钻 → 唤起 `ontology_action_dispatch`」闭环。
