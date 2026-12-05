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
| 能力路由、专家编码、动作词映射、消息模板 | 部署配置（`application.yaml` + 环境变量） | 换部署环境可能变吗？ |
| 数据事实（谁是人员列、哪列是访问路径） | **数据声明**（字段元数据） | 换数据集就变吗？→ 就不该在代码里 |
| 引擎协议、安全校验、同参去重、区间换算 | 代码 | 与业务无关的机械规则 |
| 跨业务通用的语言形状（"多少/几个/按天"） | 代码常量（可接受） | 任何业务都这么问吗？ |

**红线**：任何形如「某业务列名 / 某业务术语 / 某 Agent 编码」的字面量出现在 Java 里，都视为缺陷，必须能指向上表某一格。

## Phases

### Phase 0: 回归基线与防漂移闸门
**Status:** pending

把现在靠人肉记忆的验收变成可重复执行的东西，后面每批都用同一把尺子。

- 写一个参数化回归脚本（`ops/` 或 `quality/` 下的可复用脚本，非一次性 curl），输入一组标准问句，输出结构化结果：问句 / 期望口径 / 实际值 / 通过与否。
- 基线问句固定 8 条：12月3日异常数、指定日期登录人数与模块、上周异常数、本周按天、字段解释、非法枚举、物理表名定位、超 100 条数据集分页。
- 基线快照入库（`.tmp/` 之外，选 `quality/` 下的 json），供后续批次 diff。

验收：脚本一次运行输出 8 条 pass/fail；换一个日期参数不改脚本。
风险：SSE 接口需要登录态，脚本要能读环境变量里的凭据，不得把凭据写进仓库。

### Phase 1: 字段语义角色声明（根因层）
**Status:** pending

- `dw_dataset_field_meta` 增列 `semantic_role`（Flyway），取值集合固定：`PERSON_NAME / PERSON_ID / URI / MODULE / TIME / METRIC / DIMENSION / ENUM`。
- 数据集管理侧提供声明入口（先做内部 API + 迁移回填现有审计/异常数据集，UI 后续单独排）。
- `dataset-catalog` 返回 `semanticRole`：**声明优先，启发式兜底**，并在响应里标明该角色来自声明还是推断（`roleSource`），避免下游误以为都是权威值。
- 同步 `DICTIONARY.md`、`db-er.drawio`。

验收：对同一数据集，把某列 `semantic_role` 从 `DIMENSION` 改成 `URI`，catalog 返回随之改变且 `roleSource=DECLARED`；未声明的列仍返回推断值且 `roleSource=INFERRED`。
风险：改表需 Flyway + 字典同步；回填数据要可回滚（保留推断值作为 fallback）。

### Phase 2: Agent 改读声明（去掉列名正则）
**Status:** pending

- `DatasetQuestionParser` 的 `findUserField/findUriField/findModuleField/findUserLabelField/findUserKeyField` 改为**先读 `semanticRole`**，正则降级为兜底，并在日志里区分命中来源。
- `extractUsernameFromTask` 的中文触发词迁出：触发条件交给提示词，代码只保留「从文本里取英文标识符」的机械提取。
- 补行为测试：中文列名（`操作员` / `访问地址` / `所属模块`）+ 已声明角色 → 识别成功，且**不改任何 Java 常量**。

验收：新增一个列名完全不规范的数据集（如 `col_a/col_b/col_c` 但已声明角色），Agent 的人员/路径/模块统计仍正确。
风险：老数据集未声明 → 必须保留正则兜底，否则回归；用 Phase 0 基线做对照。

### Phase 3: 确定性回答文案外置
**Status:** pending

- 权限概览、区间按天统计、人员访问概览里的中文句式抽到配置模板（与 `ai-agent.feedback.*` 同一机制），代码只填数值与列表。
- 文案变更要有测试：改配置后输出随之变化。

验收：改一处模板文案，回答文本变化且测试通过；Java 中不再出现完整中文句子拼接。
风险：模板占位符过多会退化成新的硬编码，占位符只允许「数值 / 列表 / 已渲染子块」三类。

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
| 用户名/路径/模块字段识别仍靠正则 | ADV-193 收尾 | Phase 2 |
| `DatasetQuestionParser` 意图词表为代码常量 | ADV-193 收尾 | 暂留（跨业务通用），Phase 5 复核 |
| 确定性回答文案未抽消息目录 | ADV-193 收尾 | Phase 3 |
| `task_packet.py` 无关闭态 | ADV-193 收口 | Phase 5 |

## 执行日志

| 日期 | 批次 | 结果 | 证据 |
| --- | --- | --- | --- |
| 2026-12-05 | 计划建立 | 本文档创建，E1–E6 证据已核实 | 本文件 |
