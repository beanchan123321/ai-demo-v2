# B5 本体能力覆盖矩阵审计（2026-12-05）

> 状态：APPROVED（Bean 已确认按 §12 顺序推进，B6 执行中） | 任务：`ADV-203`（父 `ADV-78`） | 关联计划：[PLAN-20261205-agent-decoupling.md](./PLAN-20261205-agent-decoupling.md) B5
> 范围：**只审计，不改业务代码**。本文件与计划文档是本批唯一写域。
> 数据基线：`kb_service` / `ai_agent` 生产库 2026-12-05 只读查询 + `ai_agent_step` 真实运行记录。

---

## 1. 结论摘要

1. **业务工具停用是设计，不是缺陷**：`V19__20261204_retire_direct_business_tools.sql` 有意把 41 个直连业务工具置 `enabled=0`，改由 ontology-service 直连下游 REST 执行 TOOL 动作。因此 41 个 TOOL 动作在工具表"不可见"属预期。**真正的副作用**是：工具层的权限码、风险等级、审计开关对业务动作**不再生效**，治理面只剩 `ont_action` 一张表。
2. **漂移检查只验服务名，不验端点**：`OntGovernanceService.checkActionBinding` 对 TOOL 动作调用 `isSupportedDirectService`，实现是 `resolveServiceBaseUrl(targetService) != null`——只判断"这个服务名有没有配基址"。`endpoint_path` 写错、下游路由删除、参数映射失效，一律仍报 `SYNCED`。65 项 `driftedCount=0` 只能说明服务名都在白名单里，**不能作为"动作可用"的证据**。
3. **Skill 会把失败报成成功（已解决，ADV-205）**：实测 `role_compliance_audit` 运行 `387479419133886464`，4 步中 3 步返回 `classCode 不能为空` / `actionCode 不能为空`，最终 `status=COMPLETED`。根因是「未指定 `toolCode` 就执行全部 READ 工具」+「同一组参数灌给每个工具」+「只有传输失败才算 `unavailable`」。B6-2a 已改为按工具 schema 裁剪参数、业务错误计入步骤失败。
4. **动作级必填槽没有执行（已解决，ADV-207）**：`required_slots` 只存不校验。`toggle_user_status` 声明 `["userId","status"]`，`user_offboarding` 声明 `["userId"]`，但没有任何代码在分派前拦截缺失参数。B6-2b 新增 `ActionSlotResolver`，在分派前统一校验 TOOL/SKILL 必填槽。
5. **发现层有 6 个盲区**：`AccessAuditLog`、`AgentRunMetric`、`AgentStepAudit`、`DwPublishedApi`、`ExceptionLog`、`OperationLog` 没有任何动作，而唯一的发现入口 `ontology_list_actions` 只返回"有动作的类"，这 6 个类对 Agent 不可见。
6. **审批是装饰性的**：18 个类 `approval_status` 全为 `DRAFT`，但语义上下文、预览、动作分派均无 `approval_status` 门禁。
7. **脱敏只覆盖了一个类**：19 条数据绑定里只有 `User` 的一条配置了 `["PHONE","EMAIL"]`；`ExceptionLog` / `OperationLog` / `AccessAuditLog` 的 `ip` 均无脱敏规则，实测返回明文。**（2026-12-05 已修复：B6-5 / ADV-231 新增通用 `IP` 规则编码并给三类绑定追加，预览与 Agent 回答均返回 `172.30.*.*`。）**
8. **Skill 提示词数据被控制字符破坏**：6 个 Skill 的 `instructions_md` 全部含 `BEL(0x07)`，`admin_role_audit` 里 `admin_role_list` 变成 `\x07dmin_role_list`、`role:*` 变成 `\x0Dole:*`；同时 `\n` 是字面两字符而非换行。

---

## 2. 数据基线（只读核对）

| 对象 | 数量 | 说明 |
| --- | ---: | --- |
| `ont_class`（未删除） | 18 | 8 个平台基础类（`is_platform_base=1`）+ 10 个租户扩展类；另有 6 条已删除 |
| `ont_property`（未删除） | 135 | 全部 `property_kind=ATTRIBUTE`，**没有任何 METRIC 属性** |
| `ont_relation`（未删除） | 15 | 先前估计的 20 是含已删除记录的总数 |
| `ont_action`（启用） | 43 | 41 个 `TOOL` + 2 个 `SKILL`；无停用动作 |
| `ont_data_binding`（启用） | 19 | 18 类各 1 条，`User` 多 1 条（脱敏用） |
| `ont_knowledge_binding`（启用） | 3 | `User→KB_SPACE`、`User→KB_DOCUMENT`、`Role→KB_SPACE` |
| `ont_class.approval_status` | 18×`DRAFT` | 无一个类进入审批通过态 |
| `ai_tool_registry` | 47 → 48（V28 后） | 启用 6（`ontology_*` + `monitor_alert_query`），停用 41 → 42（V28 补 `dw_ai_dataset_catalog` 停用行） |
| `ai_skill` | 6 | 全部 `PUBLISHED` |
| 漂移检查结果 | 65 项 | `driftedCount=0`、`degradedCount=0`（该结果不可信，见 §5.3） |

---

## 3. 类级覆盖矩阵

图例：**发现** = Agent 能否知道这个类存在；**预览** = `ontology_preview_objects` 能否取到数据；**动作** = 是否有可执行动作。

| 本体类 | 平台基础 | 属性 | 关系 | 数据绑定 | 知识绑定 | 动作 | 发现 | 预览 | 动作 | 判定 |
| --- | :---: | ---: | ---: | ---: | ---: | ---: | :---: | :---: | :---: | --- |
| `DwDataset` | ✗ | 10 | 2 | 1 | 0 | 7 | ✓ | ✓ | ✓ | 完整（G1 已由 B6-4 补齐停用注册行） |
| `Document` | ✗ | 4 | 2 | 1 | 0 | 6 | ✓ | ✓ | ✓ | 完整（工具停用属 V19 设计） |
| `Role` | ✓ | 5 | 3 | 1 | 1 | 6 | ✓ | ✓ | ✓ | 完整（G4 已由 ADV-205 解决） |
| `User` | ✓ | 8 | 6 | 2 | 2 | 5 | ✓ | ✓ | ✓ | 完整（G5 已由 ADV-207 解决） |
| `Department` | ✓ | 6 | 3 | 1 | 0 | 4 | ✓ | ✓ | ✓ | 完整 |
| `RoleGroup` | ✓ | 8 | 3 | 1 | 0 | 4 | ✓ | ✓ | ✓ | 完整 |
| `DwSyncTask` | ✗ | 11 | 1 | 1 | 0 | 3 | ✓ | ✓ | ✓ | 完整 |
| `DwMaterializedTable` | ✗ | 7 | 0 | 1 | 0 | 2 | ✓ | ✓ | ✓ | 完整 |
| `Permission` | ✓ | 5 | 1 | 1 | 0 | 2 | ✓ | ✓ | ✓ | 完整 |
| `WikiPage` | ✗ | 3 | 1 | 1 | 0 | 2 | ✓ | ✓ | ✓ | 完整（G6 已由 B6-4 补齐 `required_perm`） |
| `DwDatasource` | ✗ | 8 | 2 | 1 | 0 | 1 | ✓ | ✓ | ✓ | 完整 |
| `KnowledgeBase` | ✗ | 2 | 2 | 1 | 0 | 1 | ✓ | ✓ | ✓ | 完整 |
| `AccessAuditLog` | ✓ | 12 | 1 | 1 | 0 | 0 | ✗ | ✓ | ✗ | 缺动作 + 脱敏 |
| `AgentRunMetric` | ✗ | **0** | 0 | 1 | 0 | 0 | ✗ | ✓ | ✗ | 缺动作 + 属性空 |
| `AgentStepAudit` | ✗ | **0** | 0 | 1 | 0 | 0 | ✗ | ✓ | ✗ | 缺动作 + 属性空 |
| `DwPublishedApi` | ✗ | 9 | 1 | 1 | 0 | 0 | ✗ | ✓（当前 0 行） | ✗ | 缺动作 |
| `ExceptionLog` | ✓ | 12 | 1 | 1 | 0 | 0 | ✗ | ✓ | ✗ | 缺动作 + 脱敏 |
| `OperationLog` | ✓ | 13 | 1 | 1 | 0 | 0 | ✗ | ✓ | ✗ | 缺动作 + 脱敏 |

覆盖统计：**发现 12/18、预览 18/18、动作 12/18**。

### 3.1 关系图（15 条，全部 `deleted=0`）

```
User --BELONGS_TO_DEPT--> Department
User --HAS_ROLE--> Role
User --IN_ROLE_GROUP--> RoleGroup
Role --HAS_PERMISSION--> Permission
RoleGroup --BELONGS_TO_DEPT--> Department
RoleGroup --CONTAINS_ROLE--> Role
Document --BELONGS_TO_DEPT--> Department
KnowledgeBase --CONTAINS_DOC--> Document
KnowledgeBase --CONTAINS_WIKI--> WikiPage
DwDataset --BELONGS_TO_DATASOURCE--> DwDatasource
DwSyncTask --SYNC_FROM--> DwDatasource
DwPublishedApi --PUBLISHES_DATASET--> DwDataset
AccessAuditLog --ACCESSED_BY--> User
ExceptionLog --OPERATED_BY--> User
OperationLog --OPERATED_BY--> User
```

关系层是这批数据里质量最好的部分：权限域（User/Role/RoleGroup/Department/Permission）与数仓域（Dataset/Datasource/SyncTask/PublishedApi）都成链，日志类也都能回溯到操作人。

---

## 4. 三段链路逐段判定

### 4.1 发现（Discover）

唯一入口是 `ontology_list_actions(classId?)`，其行为是"按类查动作"。不传 `classId` 时返回全部动作，因此**类是被动作带出来的**。

| 事实 | 证据 |
| --- | --- |
| 没有"列出全部类"的工具 | `ontology_class_list` 在注册表存在但 `enabled=0`；`monitor-triage-sop` 仍绑定它，运行时被过滤 |
| 6 个无动作类对 Agent 不可见 | 见 §3 判定列 |
| `ontology_list_actions` 入参只有数字 `classId`，不接受 `classCode` | `ai_tool_registry.input_schema_json` |
| `listActions` SQL 不过滤 `enabled` | `api/ontology-service/src/main/resources/mapper/OntBindingMapper.xml:111-123`，当前 43 个动作恰好全启用，属 latent 缺陷 |

**结论**：发现能力依赖"类必须有动作"这个副作用，属于结构性缺口，不是配置问题。

### 4.2 预览（Preview）

`ontology_preview_objects` 必须传 `classCode`，走数据绑定的 `field_mapping_json` + 行级范围 + 脱敏。

| 观察 | 证据 |
| --- | --- |
| 18 类全部有数据绑定，预览链路不缺类 | §3 数据绑定列 |
| `AgentRunMetric` / `AgentStepAudit` 本体属性为 0，但数据集侧有物理字段 | `datasetIntelligence.fieldMetas` 对 `AgentRunMetric` 返回 16 个字段 |
| `DwPublishedApi` 当前表 0 行，预览返回空集 | 实测 `rowScopeApplied` 正常，结果为 0 行 |
| 行级范围在未声明 `row_scope_field` 时回落 `tenant_id` | `ExceptionLog`/`OperationLog` 绑定 `row_scope_field=NULL`，实测 `rowScopeApplied=tenant_id=1` |

**结论**：预览不缺能力，缺的是"属性声明"——`AgentRunMetric`/`AgentStepAudit` 有数据、没本体属性，Agent 的语义上下文里看不到字段，只能靠数据绑定猜。

### 4.3 动作（Act）

43 个动作全部启用，权限码全部能在 `sys_user.sys_permission` 找到且启用（0 缺失）。但"能分派"和"工具可用"是两件事：

| 目标类型 | 数量 | 工具注册 | 启用态 | Agent 直接持有 |
| --- | ---: | --- | --- | --- |
| `TOOL` | 41 | 40 存在 / 1 悬空（`dw_ai_dataset_catalog`） | 40 个 `enabled=0` | 0 个 |
| `SKILL` | 2 | `ai_skill` 均 `PUBLISHED` | 可运行 | 0 个（按动作分派间接调用） |

**`enabled=0` 是 V19 的显式决定**：迁移脚本注释写明"TOOL 类型本体动作由 ontology-service 直连下游微服务执行，ai_tool_registry 停用已迁移至 ont_action 的直连业务工具"。所以上表第三列不是"坏了"，而是"这条路已经不再使用"。

需要区分两个问题：

- **架构问题（已解决）**：动作执行不再依赖工具注册表，避免了 ontology ↔ ai-agent 的循环依赖。
- **治理问题（仍存在）**：`ai_tool_registry` 里的 `risk_level` / `required_perm` / `enabled` 曾是动作的权限与审批依据；V19 之后这些字段对业务动作不再生效，而 `ont_action` 表**没有**承载"工具级审计开关"这类元数据。

动作分派实现：`OntSemanticEngineService.dispatchAction`（`api/ontology-service/.../OntSemanticEngineService.java:447`），走 `target_service + endpoint_path` 直连。这意味着**业务工具停用不影响动作执行**，工具注册表的 `enabled` 语义与动作可执行性脱钩。

`dw_ai_dataset_catalog` 是唯一一个"动作引用了 `target_code`，但注册表里连停用行都没有"的条目。因为 V19 只做 `UPDATE`、不做 `DELETE`，其余 40 个动作都保留了停用行。它不影响执行（直连仍可用），属元数据不一致。

---

## 5. 工具 / 技能注册一致性

### 5.1 TOOL 动作 → 注册表

41 个 TOOL 动作逐条对照结果：

| 类别 | 数量 | 明细 |
| --- | ---: | --- |
| 目标工具完全不存在 | 1 | `dw_dataset_catalog` → `dw_ai_dataset_catalog` |
| 目标工具存在但 `enabled=0` | 40 | 其余全部 |
| 目标工具存在且 `enabled=1` | 0 | — |

### 5.2 SKILL 动作

| 动作 | 目标 Skill | 状态 | `required_slots` | 绑定工具 |
| --- | --- | --- | --- | --- |
| `role_compliance_audit` | `admin-role-audit-sop` | `PUBLISHED` | `[]` | 5 个 `ontology_*` 通用工具 |
| `user_offboarding` | `admin-user-offboarding-sop` | `PUBLISHED` | `["userId"]` | 同上 |

两个 Skill 都**没有绑定任何业务工具**，只有通用本体工具，因此"Skill 编排业务步骤"目前实际是"用通用工具拼提示词"。

`monitor-triage-sop` 额外绑定了 `ontology_class_list`，该工具 `enabled=0`，运行时被 `filter(t -> Boolean.TRUE.equals(t.getEnabled()))` 过滤掉，但提示词里仍在教 Agent 调用它。

### 5.3 漂移检查覆盖范围（B6-1a 已补齐，ADV-209）

**审计时的原始实现（问题态）**：`OntGovernanceService.checkActionBinding` 对 TOOL 动作只调用 `isSupportedDirectService`，其实现只有 `resolveServiceBaseUrl(targetService) != null`——只判断"服务名有没有配基址"。`endpoint_path` 写错、下游路由删除、参数映射失效一律仍报 `SYNCED`；`checkAgentTargetEnabled` 分支对 41 个 TOOL 动作是死代码。65 项 `driftedCount=0` 只能说明服务名都在白名单，**不能作为"动作可用"的证据**。

**B6-1a 修复后（ADV-209）**：新增 `ActionDriftRules`，把"结构是否自洽"拆成独立机械规则，`checkActionBinding` 按目标类型分派：

| 目标类型 | 校验项 | 失败判定 |
| --- | --- | --- |
| TOOL | 目标服务是否配置可用基址、`endpoint_path` 非空且以 `/` 开头、路径 `{placeholder}` 是否有参数来源（`param_mapping_json` 键/值或 `required_slots`）、`param_mapping_json` 是合法 JSON 对象、`required_slots` 是合法 JSON 数组、`http_method` 在 `GET/POST/PUT/PATCH/DELETE` 内 | `DRIFTED`，detail 列出全部原因 |
| SKILL | `target_code` 非空；下游 `target-enabled` 是否启用 | 空编码或未启用 `DRIFTED`；下游不可达 `UNKNOWN` |
| 其他 | `target_type` 必须是 TOOL/SKILL | `DRIFTED` |

规则只使用结构常量，不写业务列名、业务术语或 Agent 编码；漂移文案走 `ontology.messages.action-drift-*` 消息键（权威值在 Nacos `ontology-service.yaml`，`application.yaml` 只做本地兜底）。存量 43 个动作（41 TOOL + 2 SKILL）按现有数据回放均保持 `SYNCED`：41 个 TOOL 端点非空且以 `/` 开头，参数映射均合法，两个带路径占位符的动作（`kb_reindex_space`、`kb_reindex_document`）映射完整。

**仍不覆盖的边界**：规则是静态结构校验，不请求下游验证路由是否真实存在，也不校验 `param_mapping_json` 的下游参数名是否与接口签名一致——这两类只能在运行时分派失败时暴露。`target_code` 注册行一致性由 B6-4（ADV-230）的 `governance-report` 覆盖。

---

## 6. Agent 分配

启用的 5 个 Agent 及其工具挂载：

| Agent | 挂载工具 |
| --- | --- |
| `enterprise-supervisor` | `ontology_list_actions`、`ontology_preview_objects`、`ontology_resolve_context` |
| `dw-data-specialist` | 上述 + `ontology_action_dry_run`、`ontology_action_dispatch` |
| `admin-ops-specialist` | 同 `dw-data-specialist` |
| `kb-qa-specialist` | 同 `dw-data-specialist` |
| `monitor-triage-assistant` | `monitor_alert_query` |

关键事实：**没有一个业务动作直接分配给领域 Agent**。所有 Agent 都通过 `ontology_action_dispatch` 间接执行 43 个动作，工具层的权限/风险/审计对动作不可见。

---

## 7. 权限与风险元数据

### 7.1 权限码

43 个动作的 `required_perm_code` 全部能在 `sys_user.sys_permission` 找到且 `status=1`，无悬空权限码。

### 7.2 权限码不一致

| 动作 | `ont_action.required_perm_code` | `ai_tool_registry.required_perm` |
| --- | --- | --- |
| `kb_wiki_lookup` | `kb:wiki:view` | `NULL` |

工具侧为空意味着若走工具直连路径，权限校验会被跳过；当前走动作分派路径不受影响，但两条路径的权限口径不一致。

### 7.3 风险等级不一致

| 动作 | 动作表 | 工具表 |
| --- | --- | --- |
| `create_dept` | `HIGH` | `MEDIUM` |
| `update_dept` | `HIGH` | `MEDIUM` |
| `update_user` | `HIGH` | `MEDIUM` |
| `create_role` | `HIGH` | `MEDIUM` |
| `assign_role_menus` | `HIGH` | `MEDIUM` |
| `create_role_group` | `HIGH` | `MEDIUM` |
| `kb_document_archive` | `HIGH` | `MEDIUM` |
| `kb_reindex_document` | `HIGH` | `MEDIUM` |

另有词汇口径差异：只读动作在动作表是 `LOW`，在工具表是 `READ`。

由于 V19 之后工具表不再参与业务动作执行，上述 8 处差异**当前不影响运行时**；但它是"同一动作两套风险口径"的遗留债：一旦有人按工具表重建审批门禁（例如恢复直连模式，或写治理报表），这 8 个写动作会被降级为 `MEDIUM`。

---

## 8. 审批与治理

| 事实 | 证据 |
| --- | --- |
| 运行时门禁已生效（B6-6 / ADV-236） | 语义上下文、预览、动作分派统一走 `assertApprovalAllowed`；`GET /api/ontology/classes/catalog` 只返回允许状态的类 |
| 允许状态、初始状态、可流转状态全部来自配置 | `ontology.approval.enforce / initial-status / allowed-statuses / statuses`（Nacos `ontology-service.yaml` 权威，`application.yaml` 本地兜底） |
| 存量在用类已登记为审批通过态 | Flyway `V9__ontology_approval_gate.sql`：18 个在用类 `approval_status='APPROVED'`，幂等可重放 |
| 新建类与反向生成草稿从配置的 `initial-status` 起步 | `OntModelService` / `OntGovernanceService` 读取配置；初始状态缺失或不在 `statuses` 内直接拒绝，避免产生无法判定的类 |
| 门禁开启但未下发允许集合时 fail-closed | 返回 `approval-gate-unconfigured`，不静默放行，也不静默清空目录 |
| 状态流转走 `classes/update`，非法状态返回 400 | 合法流转后失效该类语义上下文缓存，避免缓存命中绕过门禁 |

**结论**：`approval_status` 已是运行时治理门禁，不再是展示字段。关闭门禁必须显式设置 `ontology.approval.enforce=false`；文案统一走 `ontology.messages.*` 消息键（`class-not-approved` / `approval-status-invalid` / `approval-gate-unconfigured` / `approval-initial-status-missing`），Java 侧不保留第二份话术。

---

## 9. 审计 / 行级范围 / 脱敏

### 9.1 脱敏配置现状

| 类 | 数据绑定 | `row_scope_field` | `mask_rule_codes_json` |
| --- | --- | --- | --- |
| `User`（主） | `ds:386078978315649024` | `dept_id` | `[]` |
| `User`（补充） | `ds:386078967024582656` | `dept_id` | `["PHONE","EMAIL"]` |
| `ExceptionLog` | `ds:386149559488741376` | `NULL` | `["IP"]`（ADV-231 / V8 追加） |
| `OperationLog` | `ds:386149550366130176` | `NULL` | `["IP"]`（ADV-231 / V8 追加） |
| `AccessAuditLog` | `ds:386149562730938368` | `NULL` | `["IP"]`（ADV-231 / V8 追加） |
| 其余 14 类 | 各 1 条 | 多为 `NULL` | `[]` |

### 9.2 实测

| 类 | `rowScopeApplied` | `maskRulesApplied` | 结果 |
| --- | --- | --- | --- |
| `ExceptionLog` | `tenant_id=1` | `["IP"]` | `172.30.*.*`（修复前为明文） |
| `OperationLog` | `tenant_id=1` | `["IP"]` | `172.30.*.*`（修复前为明文） |
| `Role` | `dept_id in userScope(...)` | `[]` | 正常 |
| `AgentStepAudit` | `tenant_id in userScope(...)` | `[]` | 正常 |
| `DwPublishedApi` | 正常 | `[]` | 0 行 |

**结论**：行级范围没有缺口（未声明时回落 `tenant_id`，声明时按 `dept_id` 收窄）；**脱敏缺口已由 B6-5 关闭**——`IP` 作为通用规则编码（与 `PHONE` / `EMAIL` / `ID_CARD` 同级）由数据绑定声明，Java 侧不感知业务类编码；默认保留前 2 段（IPv4 `172.30.*.*`、IPv6 `2001:db8:*:*:*:*:*:*`），保留段数由 `ontology.masking.ip.keep-segments-v4` / `-v6` 配置。

---

## 10. 运行态证据

### 10.1 Skill 失败被报成成功

运行 `387479419133886464`（`role_compliance_audit`）：

| 步骤 | 工具 | 结果 |
| ---: | --- | --- |
| 1 | `ontology_preview_objects` | `{"error":"classCode 不能为空"}` |
| 2 | `ontology_action_dry_run` | `{"error":"actionCode 不能为空"}` |
| 3 | `ontology_resolve_context` | `{"error":"classCode 不能为空"}` |
| 4 | `ontology_list_actions` | `{"code":200,...}` |

Run 最终 `status=COMPLETED`，`final_answer` 取的是**最后一步**的结果（恰好成功的那步）。

根因三处，均在 `AgentOrchestratorService.dispatchSkillAction`（`api/ai-agent-service/.../AgentOrchestratorService.java:4271-4381`）：

1. 第 4306–4310 行：未指定 `toolCode` 时把**所有 READ 工具**都执行一遍。
2. 第 4339–4340 行：把**同一份 `params`** 传给每个工具，不按工具 schema 裁剪。
3. 第 4366 / 4377 行：只有 `outcome.unavailable()`（传输失败/超时）才算失败，业务 400 被当作成功。`PlatformToolExecutor.ExecutionOutcome.unavailable` 仅在异常与超时分支置 `true`。

### 10.2 `required_slots` 未被校验

`rg requiredSlots` 在 `api/**` 只命中实体、Mapper、DTO 与一条断言测试，**没有任何运行时校验**。`toggle_user_status` 声明 `["userId","status"]`，缺参时直接打到下游接口。

参数名存在双层口径：动作层是 `userId`，工具 schema 是 `id`，由 `param_mapping_json`（`{"userId":"id","id":"id","status":"status"}`）桥接。映射是完整的，因此不能简单地把 `required_slots` 拿去比工具 schema，否则会误判。

### 10.3 Skill 提示词数据损坏

> **2026-12-05 复核更正**：下表最初用 `INSTR(instructions_md, CHAR(n))` 探测，该写法在 `utf8mb4` 文本列上会因字符集转换产生**假阳性**（对干净文本也返回位置 3）。改用字节级 `LOCATE(UNHEX('07'), CAST(instructions_md AS BINARY))` 复核后，结论如下表（原表 6 个 Skill 全部打勾是探测方法造成的误判）。

| Skill | 含 `BEL(0x07)` | 含 `CR(0x0D)` |
| --- | :---: | :---: |
| `admin-role-audit-sop` | ✓ | ✓ |
| `admin-user-offboarding-sop` | ✓ | ✗ |
| `kb-qa-sop` | ✗ | ✗ |
| `monitor-triage-sop` | ✗ | ✗ |
| `dw-dataset-analytics-sop` | ✗ | ✗ |
| `dw-ops-governance-sop` | ✗ | ✗ |

复核方法：在空库按顺序重放 V1~V25（跳过 V26）得到修复前基线 `ai_agent_pre_v26`，再用二进制定位逐列核对；`dw-ops-governance-sop` 未被 V26 改写过正文，其「无控制字符」结论在当前 `ai_agent` 库上同样成立。

实际渲染（`admin-role-audit-sop`）：

```
调用 ontology_preview_objects(classCode="Role")、<BEL>dmin_role_list 或 <BEL>dmin_role_detail
检查同一用户或角色是否同时持有系统管理（SYS_ADMIN / user:* / <CR>ole:*）
```

同时全文用**字面 `\n` 两字符**而非换行，说明种子 SQL 的转义在写入时被二次解释。该 Skill 还引用了**注册表里不存在**的 `admin_role_list`。

**更正**：「字面 `\n` 两字符」这一条复核后不成立——6 个 Skill 的正文都是真实 LF 换行（字节级 `LOCATE(UNHEX('0A'))` 命中，`LOCATE(UNHEX('5C6E'))` 全部为 0）。真实损坏只有两处：`admin-role-audit-sop` 的 `\a`（BEL）与 `\r`（CR），`admin-user-offboarding-sop` 的 `\a`（BEL）。修复见 B6-7（ADV-228）。

---

## 11. 缺口清单

按"是否阻断 Agent 正确回答"排序。每条都能指到表行或代码位置。

| 编号 | 缺口 | 影响 | 证据 | 优先级 |
| --- | --- | --- | --- | --- |
| G1 | ~~`dw_dataset_catalog` 的 `target_code` 在注册表连停用行都没有~~（已解决 B6-4 / V28 补停用行） | 元数据不一致；不影响直连执行 | `ont_action.target_code` vs `ai_tool_registry` | P2 |
| G2 | V19 之后工具表不再承载业务动作的权限/风险/审计 | 治理元数据只剩 `ont_action`，缺"工具级审计开关" | `V19__20261204_retire_direct_business_tools.sql` | P1 |
| G3 | 漂移检查只验服务名白名单，不验 `endpoint_path` / 参数映射 / 目标注册 | `driftedCount=0` 无法证明动作可跑通 | `OntGovernanceService.java:369-378`、`OntologyDownstreamClient.java:108-110` | P1 |
| G4 | Skill 把业务 400 当成功，Run 报 `COMPLETED` | 用户看到"已完成"但什么都没查到 | 运行 `387479419133886464`；`dispatchSkillAction` 4366/4377 | P0 |
| G5 | `required_slots` 无运行时校验 | 缺参动作直接打下游，可能产生半写 | `rg requiredSlots` 无校验点 | P0 |
| G6 | ~~`kb_wiki_lookup` 工具侧 `required_perm` 为空~~（已解决 B6-4） | 两条执行路径权限口径不一致 | `ont_action` vs `ai_tool_registry` | P1 |
| G7 | ~~8 个写动作风险等级在工具表被降为 `MEDIUM`~~（已解决 B6-4 / V28 升 HIGH） | 若以工具表做审批门禁会漏批 | §7.3 表 | P1 |
| ~~G8~~ | 6 个类无任何动作，且发现层看不到它们 | 已修复（ADV-211）：`GET /api/ontology/classes/catalog` 返回全部在用类（含 `actionCount=0`），ADV-212 注册 `ontology_list_classes` 工具 | §3 判定列 | P1 → done |
| ~~G9~~ | `ontology_list_actions` 不过滤 `enabled` | 已修复（ADV-211）：`POST /api/ontology/actions/available` 只返回 `enabled=1`；管理端全量接口语义不变 | `OntBindingMapper.xml:111-123` | P1 → done |
| ~~G10~~ | 2 个 Skill 的 `instructions_md` 含控制字符（`admin-role-audit-sop` BEL+CR、`admin-user-offboarding-sop` BEL） | 已修复（ADV-228）：按语义还原被吞字母并整段重写；§10.3 复核更正「6 个全含 + 字面 `\n`」为误判 | §10.3 | P1 → done |
| ~~G11~~ | Skill 引用不存在/已停用的工具（`admin_role_list`、`admin_role_detail`、`admin_user_detail`、`kb_*`、`dw_dataset_recommend`、`ontology_class_list`） | 已修复（ADV-228）：统一改写为本体动作或本体发现工具，并清理 Skill/Agent 上指向停用工具的绑定 | §5.2、§10.3 | P1 → done |
| ~~G12~~ | ~~`approval_status` 全 `DRAFT` 但无门禁~~ | 已修复（B6-6 / ADV-236）：语义上下文/预览/动作分派/发现目录统一按配置的允许状态校验，V9 登记存量类为 `APPROVED` | §8 | P1 → done |
| ~~G13~~ | 三个日志类 `ip` 无脱敏 | 已修复（B6-5 / ADV-231）：通用 `IP` 规则编码 + 绑定数据配置，实测返回 `172.30.*.*` | §9 | P1 → done |
| ~~G14~~ | `AgentRunMetric` / `AgentStepAudit` 属性为 0 | 已修复（B6-8 / ADV-237）：V10 补 31 条 `ATTRIBUTE`，语义上下文分别返回 16 / 15 条 | §4.2 | P2 → done |
| G15 | ~~只读动作风险词汇 `LOW` vs `READ` 不统一~~（已解决 B6-4：映射配置化 `LOW→READ`，库内差异 0） | 跨表比较会误判 | §7.3 | P2 |
| ~~G16~~ | 没有任何 METRIC 属性（135 属性全 `ATTRIBUTE`） | 已修复（B6-8 / ADV-237）：V10 新增 7 条 `METRIC`，`metric_formula` 取自数据集 `recommendedMetrics`，运行态 `metrics` 带公式返回 | §2 | P2 → done |
| ~~G17~~ | 两个 Skill 未绑定业务工具 | 已修复（ADV-229 补齐 6 个工具绑定 + B6-8 / ADV-237 治理校验：SKILL 动作必须指向已发布且绑定分派工具的技能），`governance-report` 43 动作 0 发现 | §5.2 | P2 → done |
| ~~G18~~ | `admin-ops-specialist` 与两个 admin Skill 不在任何迁移里，只存在于当前运行库 | 已修复（ADV-229）：V27 以 `NOT EXISTS` 幂等补齐 Agent、两个 Skill 与各 6 个本体工具绑定；空库重放 V1~V27 达到 5 Agent / 6 Skill | 空库重放 `ai_agent_pre_v26b` + 现有库校验和 | P1 → done |

### 11.1 缺口状态跟踪

| 缺口 | 状态 | 证据 |
| --- | --- | --- |
| G4 | 已解决（ADV-205） | 业务错误计入步骤失败；`api/ai-agent-service` 148 项 + `common` 69 项 0 失败，基线 8/8 |
| G5 | 已解决（ADV-207） | `ActionSlotResolver` 分派前校验 `required_slots`；`api/ontology-service` 28 项 + `common` 69 项 0 失败，基线 8/8 |
| G2 | 已解决（ADV-209） | 结论写入 §5.3：V19 后 `ont_action` 是业务动作唯一治理面，权限码/风险等级/审计开关均以动作为准；`ai_tool_registry` 不再承载业务动作治理 |
| G3 | 已解决（ADV-209） | 新增 `ActionDriftRules`，TOOL 校验服务基址/端点路径/占位符来源/参数映射/必填槽位/HTTP 方法；SKILL 校验目标编码与启用状态；`api/ontology-service` 48 项 0 失败 |
| G10 | 已解决（ADV-228） | V26 按原文语义重写 5 个 Skill、`REPLACE` 修正 1 个；空库重放 V1~V26 后 6 个 Skill 的 BEL/CR/NUL 字节全 0，LF 真实存在 |
| G11 | 已解决（ADV-228） | 提示词统一走 `ontology_action_dispatch` / `ontology_list_*`；`ai_skill_tool_rel` 与 `ai_agent_tool_rel` 中指向「不存在或 `enabled=0`」工具的绑定为 0 行 |
| G18 | 已解决（ADV-229） | V27 补齐 `admin-ops-specialist` / `admin-role-audit-sop` / `admin-user-offboarding-sop`；空库重放后 5 Agent / 6 Skill，三个主体各 6 个本体工具绑定且无重复 |
| G1、G6、G7、G15 | 已解决（B6-4 / ADV-230） | V28 修数 + `governance-report/align` 数据驱动比对 |
| G13 | 已解决（B6-5 / ADV-231） | `OntologyDownstreamClient` 支持 `IP` 规则（IPv4/IPv6、递归 Map/List）；V8 幂等给三类绑定追加 `IP`；运行 `387623352635752448` SSE 全链路 0 明文 IP |
| G12 | 已解决（B6-6 / ADV-236） | 审批门禁配置化：`allowed-statuses` / `initial-status` / `statuses` 全部来自 Nacos；门禁缺失 fail-closed；`classes/update` 非法状态 400 并失效缓存；V9 幂等登记存量类 |
| G8–G9 | 已解决（ADV-211 / ADV-212） | 类目录覆盖全部在用类；`actions/available` 只返回 `enabled=1`，见 §12 B6-3 |
| G14、G16–G17 | 已解决（B6-8 / ADV-237） | V10 补 31 属性 + 7 METRIC；语义上下文 16/4、15/3；`governance-report` 0 发现；基线 8/8 |

---

## 12. B6 子批建议

原则：一批只解决一类缺口，每批单独 `impact` + 测试 + 基线；**不写死业务列名、Agent 编码、中文规则**，稳定配置走 Nacos，话术走 `ai_agent.system_prompt`。

| 子批 | 目标 | 覆盖缺口 | 写域 |
| --- | --- | --- | --- |
| B6-1 | 漂移检查补盲区：区分"服务名可达"与"端点/参数可用"，并把 V19 后的治理面（`ont_action` 为唯一事实源）写进结论 | G2、G3 | `api/ontology-service`（done：ADV-209） |
| B6-2a | Skill 执行语义：按工具 schema 裁剪参数、业务错误计入失败 | G4 | `api/ai-agent-service`（done：ADV-205） |
| B6-2b | 动作分派前校验 `required_slots`，按 `param_mapping_json` 解析双层命名 | G5 | `api/ontology-service`（done：ADV-207） |
| B6-3 | 发现层补全：新增"列类"能力（或恢复 `ontology_class_list`），`listActions` 过滤 `enabled` | G8、G9 | `api/ontology-service` + 注册表数据（done：ADV-211/212） |
| B6-4 | 治理元数据对齐：权限码、风险等级、`READ/LOW` 词汇统一 | G1、G6、G7、G15 | `api/ai-agent-service` + 数据（done：ADV-230） |
| B6-5 | 脱敏补齐：日志类 `ip` 脱敏规则 + 绑定配置 | G13 | 数据 + `api/ontology-service`（done：ADV-231） |
| B6-6 | 审批门禁：`approval_status` 参与运行时判定（或明确废弃该字段） | G12 | `api/ontology-service`（done：ADV-236） |
| B6-7 | Skill 提示词数据修复：去控制字符、还原换行、剔除不存在工具 | G10、G11 | Flyway 数据修复 |
| B6-8 | 属性/指标补全：`AgentRunMetric`、`AgentStepAudit` 属性声明与 METRIC 支持 | G14、G16、G17 | `api/ontology-service` + 数据（done：ADV-237） |

依赖顺序：**B6-2 最先做**（它直接造成"每次都答错"，且不需要任何策略决定）→ B6-1 → B6-3 → 其余可并行。B6-4 已并入 `G1`（补停用行）并升级为数据驱动比对：`governance-report` 报差异、`governance-align` 按动作单向对齐，比对规则全部来自 `ai-agent.tool-governance.*`。

### 12.1 B6-5 执行结论（ADV-231，2026-12-05）

**通用规则，不写业务类编码**：`IP` 与 `PHONE` / `EMAIL` / `ID_CARD` 同级，是 `mask_rule_codes_json` 里的规则编码。`OntologyDownstreamClient#maskRow` 只按绑定声明的规则执行，递归处理 Map/List；新增日志类或换字段名只需补数据绑定，Java 不改。

**配置化口径**（权威值在 Nacos `ontology-service.yaml`，本地 `application.yaml` 兜底）：

```yaml
ontology:
  masking:
    ip:
      keep-segments-v4: 2   # 172.30.0.7 -> 172.30.*.*
      keep-segments-v6: 2   # 2001:db8:... -> 2001:db8:*:*:*:*:*:*
```

**数据配置（V8，幂等）**：给 `AccessAuditLog` / `ExceptionLog` / `OperationLog` 三个数据绑定追加 `IP`；已含 `IP`/`ip` 时不重复追加，非数组或非法 JSON 先归一为空数组再追加。

**同批关闭的三个连带缺陷**（均由真实工作台复测暴露）：

1. **18 位雪花 ID 被误判为身份证**：新增统一实现 `common/.../SensitiveTextMasker`，身份证必须同时满足省级区划、合法出生日期与 GB 11643 校验位；`GuardrailService` 与 `OntologyDownstreamClient` 共用，`386744079657992192` 这类 ID 保持完整。
2. **跨类动作规则匹配**：`OntSemanticEngineService#maskActionResult` 不再只按动作所属类取绑定，改为读取全部启用绑定并按数据集标识归一化匹配（兼容 `ds:` 前缀、schema 限定名、大小写），多绑定合并规则；匹配不到才回退动作所属类。动作结果的脱敏规则因此跟着数据集走。
3. **子专家直接点名动作编码**：专家拥有 `ontology_action_dispatch` 而模型未绑定工具编码时，`AgentOrchestratorService` 透明改写为统一动作分派参数 `{actionCode, params}`（保留 `approvalTicketId`）；动作是否合法、是否越权仍由 ontology-service 判定，Java 不写业务动作分支。

**模块维度识别**：`DatasetQuestionParser` 把明文 IP、脱敏 IP、IP 主机 URL 判为不可读模块值，改按访问路径归并；`GlobalLogFilter` 优先记录路由逻辑服务名（`lb://admin-api` → `admin-api`），不再记录负载均衡后的 Pod IP。部署后经网关访问 `/api/admin/config/public`，新增审计行 `387625868916162560` 的 `service_name=admin-api`，运行态确认修复生效。

**验证**：`api/ai-agent-service` + `gateway/admin-gateway` 测试与打包通过（`DatasetQuestionParserTest` 23 项、`GlobalLogFilterServiceNameTest` 3 项、`OntologyMaskingTest` 覆盖 IPv4/IPv6/嵌套/误判）；两个镜像重建后容器 healthy。工作台实跑：

| 问题 | 运行 ID | 结果 |
| --- | --- | --- |
| 列出12月3日异常日志的最近3条记录，包含IP | `387623352635752448` | SSE 明文 IP 命中 0、脱敏 IP 命中 6、ID 误打码 0；回答为 `172.30.*.*` |
| 今天有多少人登录过系统，他们是谁，访问过什么模块 | `387623298143354880` | `bean2` 当日 168 次访问；monitor 75 / admin 67 / agent 12 / warehouse 11 / bi 2 / kb 1；明确披露审计日志无登录动作路径，口径为「当天有访问记录的用户」 |

### 12.2 B6-6 执行结论（ADV-236，2026-12-06）

**门禁入口**：`OntSemanticEngineService#assertApprovalAllowed` 统一判定语义上下文、预览与动作分派；动作先按 `classId` 找所属类，再走同一判定。`OntBindingService` 的 `classCatalog` 只返回允许状态的类，避免 Agent 选中后调用必失败。

**配置口径**（Nacos `ontology-service.yaml` 权威，`application.yaml` 本地兜底）：

```yaml
ontology:
  approval:
    enforce: true
    initial-status: DRAFT
    allowed-statuses: [APPROVED]
    statuses: [DRAFT, PENDING, APPROVED, REJECTED]
```

**写侧**：`classes/update` 的 `approvalStatus` 不在 `statuses` 内返回 400；合法流转后失效该类语义上下文缓存。新建类与反向生成草稿读取 `initial-status`，缺失或非法直接拒绝。门禁开启但 `allowed-statuses` 为空时按未配置拒绝（`approval-gate-unconfigured`），不静默放行。

**数据**：V9 将存量在用类登记为 `APPROVED`，幂等可重放；空库重放 V1–V9 与现有库结果一致。

**运行时验证**：APPROVED 语义上下文 200 → 改 DRAFT 落库成功 → 语义上下文 403（配置文案）、动作分派 403、catalog 隐藏该类 → 非法状态 `BOGUS` 400 → 恢复 APPROVED 后语义上下文与 catalog 恢复。期间发现并修复 `OntClassMapper.xml` 的 `update` 漏写 `approval_status`（审批流转只在内存生效），补 XML 渲染级回归测试。`mvn -pl api/ontology-service -am test`：common 73 项 + ontology-service 74 项 0 失败；Phase 0 基线 8/8 PASS（`baseline-20261206-065458.json`）；GitNexus 13 files / 18 symbols / affected 0 / risk `low`。

### 12.3 B6-8 执行结论（ADV-237，2026-12-06）

**数据声明（V10）**：`AgentRunMetric` 补 16 条 `ATTRIBUTE` + 4 条 `METRIC`，`AgentStepAudit` 补 15 条 `ATTRIBUTE` + 3 条 `METRIC`。属性编码与数据绑定数据集对外暴露的物理列名一致；`METRIC` 行以 `metric_` 前缀命名，`metric_formula` 只取该数据集 `recommendedMetrics` 已有的聚合口径（`COUNT(id)` / `SUM(...)` / `AVG(...)`），不在迁移里发明业务口径。类按 `code` 定位、属性按 `(tenant_id, class_id, code, deleted)` 判重，不写死 `class_id`，可重复执行。

**Skill 治理（不写死技能编码）**：`ToolGovernanceConsistencyService` 对 SKILL 动作新增三项校验——技能存在、`PUBLISHED`、且已绑定配置项 `ai-agent.tool-governance.skill-dispatch-tool` 指定的分派工具；发现码 `SKILL_MISSING` / `SKILL_NOT_PUBLISHED` / `SKILL_DISPATCH_MISSING`。`skill-dispatch-tool` 由 `AiAgentConfigValidator` 强制校验，Nacos `ai-agent-service.yaml` 与本地 `application.yaml` 均为 `ontology_action_dispatch`。

**提示词**：新增 `ontology-metrics` 片段，说明 `metrics[].code` 只是口径标识，查询必须使用 `metricFormula` 中的物理字段；片段按 `when-tools` 挂到本体工具，未写进 Java。

**验证**：V10 在临时库实跑通过（38 条属性、7 条指标，重复执行不增行）；真实库 `kb_service` 为 16+4 / 15+3，V10 `success=1`，`METRIC` 空公式 0 条。运行态 `semantic-context`：`AgentRunMetric` 16 属性 / 4 指标、`AgentStepAudit` 15 属性 / 3 指标，公式完整；`governance-report` 43 动作 / 49 工具 / `consistent=true` / 0 发现。`mvn`：ontology-service 74、ai-agent-service 229、common 73，0 失败；Phase 0 基线 8/8 PASS（`baseline-20261206-073343.json`）；GitNexus detect-changes 6 files / 8 symbols / affected 0 / risk `low`。

---

## 13. 未覆盖与限制

1. **未执行 `user_offboarding`**：该 Skill 会停用账号，属破坏性副作用，只做静态审计。
2. **未做全量动作 dry-run**：41 个 TOOL 动作涉及写操作，未逐个预演，只核对了元数据与可执行链路。
3. **`datasetIntelligence.fieldMetas` 与本体属性的映射关系未逐字段比对**：只确认了 `AgentRunMetric` 有 16 个物理字段、0 个本体属性。
4. **未验证 Nacos 侧是否覆盖了本文所述配置**：本批只读库与代码。
5. **`verify_agents.py` 有 9 个既有失败**，与本批无关，未作为通过依据。

---

## 14. 待 Bean 确认事项

1. ~~B6 是否按 §12 顺序推进（B6-2 → B6-1 → B6-3 → 其余）~~ **已确认**：按该顺序推进；B6-2 已拆为 B6-2a（ADV-205）与 B6-2b（ADV-207）并完成。
2. V19 之后工具表已退出业务动作执行链路，是否**承认这个现状**（`ont_action` 为唯一治理面），还是要给 `ont_action` 补上"工具级审计开关"这类字段。
3. ~~`approval_status` 是补门禁，还是明确废弃（当前 18 个类全 `DRAFT`，若补门禁会立刻阻断全部 Agent 业务动作）。~~ **已定**：补门禁（B6-6 / ADV-236）；允许状态、初始状态与可流转状态走 `ontology.approval.*` 配置，存量类登记为 `APPROVED`，新建类从 `DRAFT` 起步。
4. ~~日志类 `ip` 脱敏是否统一按"保留前 3 段"或"完全掩码"，需给出脱敏规则口径。~~ **已定**：B6-5 采用「保留前 2 段」，保留段数走 `ontology.masking.ip.keep-segments-v4/-v6` 配置，可随口径调整。
