# 计划：Agent 去硬编码与数据认知补全（2026-12-05 起）

> 本文是这条线的唯一事实源。执行时按 Phase 顺序推进，每批结束回写状态与执行日志；发现的新问题只进「发现池」，不在批内顺手做。

## Goal

让「问什么、查哪个字段、怎么回答」由**数据与配置声明**决定，而不是由 Java 里的中文词表和列名正则决定；同时把本体的能力缺口和治理工具的 schema 缺口补齐，使新增一个数据集或换一套业务术语时**不需要改代码**。

## 现状与证据（2026-12-05 核实）

| 编号 | 事实 | 证据位置 |
| --- | --- | --- |
| E1 | 字段元数据表只有 `field_name / display_name / alias / enum_values / is_sensitive / is_indexed / description`，**没有语义角色列** | `api/data-warehouse/src/main/resources/db/dw-bi-schema.sql:60` |
| E2 | catalog 返回的 `semanticType` 是**猜**出来的：按字段类型、列名正则、`groupType`、`isPrimary` 推导 | `InternalOntologyController.resolveSemanticType`（约 289 行） |
| E3 | Agent 的人员/路径/模块识别全部靠列名与中文名正则 | `DatasetQuestionParser` 的 `USER_FIELD` / `URI_FIELD` / `MODULE_FIELD` / `USER_LABEL_FIELD` / `USER_KEY_FIELD`（约 757–830 行） |
| E4 | 用户名提取靠中文触发词 + 英文 token 正则 | `AgentOrchestratorService.extractUsernameFromTask`（约 2663 行） |
| E5 | 面向用户的确定性回答是 Java 里的中文句式拼接 | `AgentOrchestratorService` 约 2700–2800（权限概览）、3700–3800（区间按天统计） |
| E6 | 治理工具无法表达「已关闭的业务任务包」 | `.agent/tools/agent_core.py` 的 `PHASE0_ACTIVE_STATES` 与 `requires_phase0` 分支 |

结论：E3/E4 不是「正则写得不够好」，而是**上游没有可读的声明**（E1/E2）。先补声明，再让 Agent 读声明，才可能做到「换件事也成立」。

## 分类原则（决定一段逻辑写在哪）

| 内容性质 | 归属 | 判定问题 |
| --- | --- | --- |
| 业务口径、委派规则、失败话术、参数怎么填 | Agent 提示词（`ai_agent.system_prompt`，Flyway 增量） | 换个模型也该这么说吗？ |
| 跨环境一致、但运维可能要调的部署配置（能力路由、专家编码、动作词、反馈模板） | **Nacos**（`ai-agent-service.yaml` / `nacos-common.yaml`） | 换环境不用改，但换业务接法要改吗？ |
| 每环境不同的值（服务地址、账号、开关） | 环境变量（`application.yaml` 只留占位与本地最小兜底） | 换个环境必须变吗？ |
| 数据事实（谁是人员列、哪列是访问路径） | **数据声明**（字段元数据） | 换数据集就变吗？→ 就不该在代码里 |
| 引擎协议、安全校验、同参去重、区间换算 | 代码 | 与业务无关的机械规则 |
| 跨业务通用的语言形状（"多少/几个/按天"） | 代码常量（可接受） | 任何业务都这么问吗？ |

**红线**：任何形如「某业务列名 / 某业务术语 / 某 Agent 编码」的字面量出现在 Java 里，都视为缺陷，必须能指向上表某一格。

### 配置归属与 Nacos 迁移清单

`ai-agent-service` 已导入 `optional:nacos:ai-agent-service.yaml` 与 `optional:nacos:nacos-common.yaml`，因此下列**稳定配置**最终应落在 Nacos，`application.yaml` 只保留本地启动的最小兜底，Java 里不得再有第二份副本：

| 配置键 | 现在的位置 | 目标 | 说明 |
| --- | --- | --- | --- |
| `ai-agent.action-uri-tokens` | `application.yaml` | Nacos | 业务动作词 → 路径片段，接入新业务域只改 Nacos |
| `ai-agent.capability-routes` | `application.yaml` | Nacos | 能力 → 承接专家 |
| `ai-agent.supervisor-blocked-tools` | `application.yaml` | Nacos | 主管层能力边界 |
| `ai-agent.dataset-specialist-code` | `application.yaml`（含 env 占位） | Nacos + env 覆盖 | 编码属部署事实 |
| `ai-agent.user-access-specialist-code` | 同上 | Nacos + env 覆盖 | 同上 |
| `ai-agent.ontology-dispatch-specialist-codes` | `application.yaml` | Nacos | 动作直调白名单 |
| `ai-agent.feedback.*` | `application.yaml` | Nacos | 模型可见反馈文案 |
| Agent 提示词 | DB `ai_agent.system_prompt` | **保持 DB** | 随版本演进、需审计留痕，不迁 Nacos |

验收口径：

1. 改 Nacos 中的上述键后**不需要重新构建镜像**；当前 `AiAgentProperties` 未加 `@RefreshScope`，因此需要重启容器才生效，若要求热更新须单独立项（不在本计划内偷偷加）。
2. 同一配置键在 Java / `application.yaml` / Nacos 中只能有一份权威值，评审时用 `rg` 抽查键名确认无重复字面量。
3. 本地无 Nacos 时仍能用 `application.yaml` 的最小兜底启动，且兜底值不得包含具体业务数据集或业务列名。

## Phases

### Phase 0: 回归基线与防漂移闸门
**Status:** done（2026-12-05）

把现在靠人肉记忆的验收变成可重复执行的东西，后面每批都用同一把尺子。

- 参数化回归脚本 `quality/agent-e2e/run_baseline.py` + 用例 `cases.json`：问句、期望、地址全部在 JSON，脚本只做鉴权、SSE 消费、比对。
- 基线固定 8 条：12月3日异常数、指定日期登录人数与模块、上周异常数、本周按天、字段解释、非法枚举、最近 7 天、第二个数据集字段解释。
- 报告写入 `.artifacts/agent-e2e/`（已 gitignore），供后续批次 diff。

验收：`py -3 quality/agent-e2e/run_baseline.py` 一次运行输出 8 条 pass/fail；换日期只改 `cases.json`。
证据：2026-12-05 10:40 全量运行 **8/8 PASS**（`baseline-20261205-104026.json`）。
风险与已踩坑：

1. 内部鉴权过滤器只认 `X-Internal-Token`（不是身份签名头），脚本已补齐；头名在 `cases.json` 的 `internalTokenHeader` 配置。
2. 身份必须是 Redis `auth:permissions:{userId}` 里有快照、且具备 `warehouse:dataset:view` 的真实用户；`AGENT_USER_ID` 无默认值，按环境传入，避免把某环境的用户 ID 写死。
3. `AGENT_USER_ID` 缺权限时表现为「数据集清单读取失败」而不是 403，排查时先看 `ai-agent-service` 日志里的权限码。

### Phase 1: 字段语义角色声明（根因层）
**Status:** done（2026-12-05）

- `dw_dataset_field_meta` 增列 `semantic_role`（Flyway），取值集合固定：`PERSON_NAME / PERSON_ID / URI / MODULE / TIME / METRIC / DIMENSION / ENUM`。
- 数据集管理侧提供声明入口（先做内部 API + 迁移回填现有审计/异常数据集，UI 后续单独排）。
- `dataset-catalog` 返回 `semanticRole`：**声明优先，启发式兜底**，并在响应里标明该角色来自声明还是推断（`roleSource`），避免下游误以为都是权威值。
- 同步 `DICTIONARY.md`、`db-er.drawio`。

验收：对同一数据集，把某列 `semantic_role` 从 `DIMENSION` 改成 `URI`，catalog 返回随之改变且 `roleSource=DECLARED`；未声明的列仍返回推断值且 `roleSource=INFERRED`。
风险：改表需 Flyway + 字典同步；回填数据要可回滚（保留推断值作为 fallback）。

实现与证据（ADV-194）：

- `SemanticRole` 枚举承载 8 个取值与合法性校验；角色值是数据，不是 Java 里的列名判断。
- 内部声明接口 `POST /internal/dataset-field-meta/semantic-roles`（按 datasetId + fieldName 批量声明，非法角色/越界列整体 400 不落库）。
- `saveFieldMetas` 先快照已声明角色再删重建，AI 重新生成元数据不会清空人工声明；入参显式给值时才覆盖。
- V7 迁移在已运行环境实测：`flyway_schema_history_data_warehouse` 版本 7 success=1；异常日志回填 6 列、访问审计回填 6 列。
- 线上 catalog 实测：`module/http_method/request_uri/operator_id/operator_name/create_time` 返回 `DECLARED`，其余列返回 `INFERRED`。
- 单测：`SemanticRoleTest` 4 项、`InternalDatasetFieldMetaControllerTest` 5 项、`DataIntelligenceServiceImplSemanticRoleTest` 4 项、`InternalOntologyControllerTest` 13 项；`api/data-warehouse` 全模块测试 0 失败。
- ER 图结论：`docs/diagrams/db-er.drawio` 只覆盖 admin/sys_user 等表，不含任何 `dw_*` 表，本批不改；如需补数仓 ER 图另立任务。
- 字典：`DICTIONARY.md` 补 `semantic_role` 列说明，概览列数 11 → 12。

### Phase 2: Agent 改读声明（去掉列名正则）
**Status:** done（2026-12-05）

- `DatasetQuestionParser` 的 `findUserField/findUriField/findModuleField/findUserLabelField/findUserKeyField` 改为**先读 `semanticRole`**，正则降级为兜底，并在日志里区分命中来源。
- `extractUsernameFromTask` 的中文触发词迁出：触发条件交给提示词，代码只保留「从文本里取英文标识符」的机械提取。
- 补行为测试：中文列名（`操作员` / `访问地址` / `所属模块`）+ 已声明角色 → 识别成功，且**不改任何 Java 常量**。

验收：新增一个列名完全不规范的数据集（如 `col_a/col_b/col_c` 但已声明角色），Agent 的人员/路径/模块统计仍正确。
风险：老数据集未声明 → 必须保留正则兜底，否则回归；用 Phase 0 基线做对照。

实现与证据（ADV-195）：

- `findUserFields` 先按 `PERSON_ID → PERSON_NAME` 顺序取声明列；`findUriField`/`findModuleField`/`findUserLabelField`/`findUserKeyField` 同样声明优先，未声明才回落到原列名/显示名正则，存量数据集行为不变。
- `extractUsernameFromTask` 删除「角色/权限/账号/用户」中文触发词判断，只保留唯一英文标识符的机械提取；是否查账号权限由路由与提示词决定。
- 来源日志用独立 logger `dataset-semantic`，输出 `source=DECLARED|INFERRED`；级别由 `ai-agent.semantic.trace-level` 控制（默认 INFO，Nacos `ai-agent-service.yaml` 可覆盖，无需改代码）。
- 新增测试：不规范列名（`col_a/col_b/col_c/col_d`）仅靠声明即可识别；声明与正则冲突时声明优先；无中文触发词仍能提取用户名；多候选时返回空。
- 全量回归：`api/ai-agent-service` 110 项测试 0 失败；部署新镜像后 Phase 0 基线 **8/8 PASS**（`baseline-20261205-111506.json`）；运行日志实测出现 `source=DECLARED field=access_uri` 与 `source=INFERRED field=service_name`。
- GitNexus：risk `low`，changed 9，affected 0。

### Phase 3: 确定性回答文案外置
**Status:** in_progress（第一批 ADV-196、第二批 ADV-197 完成）

- 权限概览、区间按天统计、人员访问概览里的中文句式抽到配置模板（与 `ai-agent.feedback.*` 同一机制），代码只填数值与列表。
- 文案变更要有测试：改配置后输出随之变化。

验收：改一处模板文案，回答文本变化且测试通过；Java 中不再出现完整中文句子拼接。
风险：模板占位符过多会退化成新的硬编码，占位符只允许「数值 / 列表 / 已渲染子块」三类。

实现与证据（ADV-196，第一批）：

- 新增 `ai-agent.answer-templates.*`（`AiAgentProperties.AnswerTemplates`），默认值同时写在配置类与 `application.yaml`，Nacos `ai-agent-service.yaml` 可覆盖。
- 已外置：单日/区间计数结论、区间范围描述、区间按天统计（标题/表头/行/合计）、条件无法映射说明（缺字段、枚举不支持、取值无法过滤、可用字段、未生成结果、建议）。
- 编排层只调用 `tpl(模板, 键值对...)` 填运行时事实，判断分支与查询逻辑未改；未配置模板时输出与改动前一致。
- 测试：`AiAgentPropertiesBindingTest` 验证模板可从真实 YAML 绑定；`AgentOrchestratorServiceTest` 新增「覆盖 `count-answer` 后输出随之变化」。
- 回归：`api/ai-agent-service` 59 项定向测试 0 失败（全模块 111 项 0 失败）；Phase 0 基线 8/8 PASS（`baseline-20261205-112347.json`）。
- 本批未覆盖（下一批）：子专家委派提示语等剩余中文句式。

实现与证据（ADV-197，第二批）：

- 权限概览：标题、账号状态、部门、角色、角色组、权限合计、模块明细、省略提示、状态/部门/角色/角色组/明细占位、查询失败与无数据提示全部改为 `access-overview-*` 模板。
- 人员访问概览：空结果、结论、记录描述、名单分隔符与收尾、按用户模块标题、区间/单日口径、模块行、脚注、口径说明、动作范围、无动作字段说明全部改为 `users-*` 模板。
- 其余中文碎片一并外置：列表分隔符 `access-overview-list-separator`、姓名包装 `access-overview-real-name`、条件范围分隔符与包装 `users-scope-separator` / `users-scope-wrapper`、次数缺失占位 `users-unknown-count`。
- 展示上限 `access-overview-max-modules` 改为配置（默认 8）；配置成 0 或负数时按 1 处理，避免错误配置把明细全部吞掉。
- 稳定文案同步发布到 Nacos `ai-agent-service.yaml`（`ai-agent.answer-templates.*`，52 个键），本地 `application.yaml` 保留同名默认值，配置中心可覆盖。
- 生效方式实测：发布后服务端收到 `ConfigChangeNotifyRequest`，但日志为 `Refresh keys changed: []`，运行中不生效；重启容器后回答出现临时标记 `NACOS-MARKER`，证明启动时按 Nacos 取值。结论：文案属稳定配置，改后需重启生效（已记入发现池）。
- 测试：`AgentOrchestratorServiceTest` 覆盖模板覆盖生效、上限截断（2/3 模块）、上限误配为 0、条件范围包装；`AiAgentPropertiesBindingTest` 覆盖新增键从真实 YAML 绑定。
- 回归：`api/ai-agent-service` 61 项定向测试 0 失败（全模块 114 项 0 失败）；部署新镜像后 Phase 0 基线 8/8 PASS（`baseline-20261205-113808.json`）。

### Phase 4: 本体能力补全（先审计后补齐）
**Status:** pending

- 审计：枚举 `ont_class / ont_action / ont_binding` 与 Agent 实际用到的工具，输出覆盖矩阵——每个本体类是否具备「发现 → 预览 → 动作」三段，权限与审计口径是否一致。
- 按矩阵补齐缺口（预期缺口：非数据集类的 catalog 动作、动作级字段校验、跨类关系查询）。
- 审计结论先给 Bean 确认再动代码，避免补出一堆没人用的动作。

验收：矩阵中每个在用本体类三段齐全；新增动作走统一权限/审计/脱敏链路并有测试。
风险：本体改动影响面大，必须逐动作做 impact 复核。

### Phase 5: 提示词整合与治理 schema 收口
**Status:** pending

- 提示词单一事实源审计：V9–V24 累积的段落做一次去重与冲突检查，输出「段落 → 归属版本」清单。
- `task_packet.py` 补「已关闭业务任务包」合法态（或引入 `agents/tasks/archive/`），走 `standards-change-proposal`，不自行批准。

验收：提示词无重复段落（人工评审 + 段落清单）；治理工具能表达关闭态且 `phase0_guard` 行为不变。
风险：提示词重排会改变模型行为，必须用 Phase 0 基线全量回归。

## 防漂移纪律（每批必须遵守）

1. 开工前读本文，确认当前 Phase；结束前更新 `**Status:**` 与执行日志。
2. 每批对应一个 Jira 执行任务（ADV-xxx），任务包 `scope.write` 只覆盖本批文件；`agents/tasks/.active-task.json` 指向本批。
3. 每批结束跑 Phase 0 基线全量 8 条，结果贴进执行日志；不通过不进下一批。
4. 批内发现的新问题只写进「发现池」，**不在本批修**，避免范围膨胀。
5. 每批结束提交 + 推送 + Jira 流转，批次之间可回滚。
6. 任何新增字面量（业务列名、业务术语、Agent 编码）都要在评审时指出归属，指不出就退回。

## 发现池（不在当前批处理）

| 发现 | 来源 | 去向 |
| --- | --- | --- |
| 用户名/路径/模块字段识别仍靠正则 | ADV-193 收尾 | Phase 2 已改为声明优先、正则兜底（ADV-195） |
| `DatasetQuestionParser` 意图词表为代码常量 | ADV-193 收尾 | 暂留（跨业务通用），Phase 5 复核 |
| 确定性回答文案未抽消息目录 | ADV-193 收尾 | Phase 3 已外置计数/按天统计/条件无法映射（ADV-196）与权限概览/人员访问概览（ADV-197）；子专家委派提示语待下一批 |
| `task_packet.py` 无关闭态 | ADV-193 收口 | Phase 5 |
| 基线依赖真实用户权限快照（Redis），非代码问题 | Phase 0 执行 | 已写入 `quality/agent-e2e/README.md`，属环境约束 |
| `AiAgentProperties` 未加 `@RefreshScope`，Nacos 改动需重启才生效 | Phase 0 核实 | Phase 3 实测确认：发布后日志 `Refresh keys changed: []`，重启才生效；热更新机制待独立批次评估 |
| 基线用例把会随当日数据增长的合计写死（本周按天=42） | Phase 1 收口复跑 | 已改为 `sumCheck` 明细求和自洽；后续新增用例沿用该约束 |
| `db-er.drawio` 只覆盖 admin/sys_user，不含任何 `dw_*` 表 | Phase 1 核实 | 数仓 ER 图补齐另立任务，不在本计划内顺手做 |

## 执行日志

| 日期 | 批次 | 结果 | 证据 |
| --- | --- | --- | --- |
| 2026-12-05 | 计划建立 | 本文档创建，E1–E6 证据已核实 | 本文件 |
| 2026-12-05 | Phase 0 基线 | 脚本 + 8 条用例入库，全量 8/8 PASS；补 Nacos 归属与迁移清单 | `quality/agent-e2e/`、`.artifacts/agent-e2e/baseline-20261205-104026.json` |
| 2026-12-05 | 基线用例去硬编码 | 「本周按天」不再写死合计 42，改为 cases.json 声明正则 + 脚本做明细求和比对；当日新增日志不再误报 | `0796f55`、`.artifacts/agent-e2e/baseline-20261205-105827.json`（8/8） |
| 2026-12-05 | Phase 1 语义角色（ADV-194） | V7 加列并回填日志数据集；catalog 返回 DECLARED/INFERRED；新增声明接口与 4 项保留测试；data-warehouse 全模块测试 0 失败 | `e5f88c3`、Flyway v7 success=1 |
| 2026-12-05 | Phase 1 收口基线 | 部署新镜像后全量 8/8 PASS | `.artifacts/agent-e2e/baseline-20261205-105827.json` |
| 2026-12-05 | Phase 2 声明优先（ADV-195） | 人员/路径/模块字段先读 semanticRole；用户名提取去掉中文触发词；来源日志可配置级别 | `baseline-20261205-111506.json`（8/8）、`api/ai-agent-service` 110 项测试 0 失败 |
| 2026-12-05 | Phase 3 第一批文案外置（ADV-196） | 新增 `answer-templates`，计数/按天统计/条件无法映射改读配置；判断分支未动，未配置时输出不变 | `api/ai-agent-service` 59 项定向测试 0 失败、`baseline-20261205-112347.json`（8/8） |
| 2026-12-05 | Phase 3 第二批文案外置（ADV-197） | 权限概览与人员访问概览改读配置模板，模块上限可配；稳定文案同步 Nacos `ai-agent-service.yaml` | `api/ai-agent-service` 61 项定向测试 / 全模块 114 项 0 失败、`baseline-20261205-113808.json`（8/8） |
