# ADV-29 任务上下文（v1-docs-absorption-round2）

- 任务：ADV-29「图表与可视化设计方向吸收：v1 02-design CHART_DESIGN 与 DATA_VIZ 残留复核」
- 执行模式：STANDARD（agents/CONTRACT.md 第 0 节三档口径；本任务为跨仓库文档比对与 DRAFT 提案，不触代码与运行时）
- 执行单元：documentation（tech_writer），写域仅限 docs/agents/v1-docs-absorption-round2/adv-29/
- 日期：2026-11-21

## Goal

对 v1 docs/02-design/CHART_DESIGN.md 与 docs/03-interaction/DATA_VIZ_INTERACTION.md 做条款级残留复核：判定每条条款已被 v2 哪份已生效规范的哪条规则覆盖；未被覆盖的真实增量按 STANDARDS-CHANGE 九项结构起草 DRAFT 提案并写明归属建议；v2 已批准规范一律不修改。

## AC（验收标准）

1. AC-1：CHT-01～CHT-05 与 VIX-01～VIX-05 逐条有判定（吸收 / 已被 SC-001/SC-003 覆盖 / 仍参考 / 不迁移）与理由，记录于 disposition.md。
2. AC-2：判定附与已生效规范的条款对照表，规范条目落到具体规则 ID（SPEC-DATA-WAREHOUSE-XX、SPEC-INTERACTION-STATE-FEEDBACK-XX 等）。
3. AC-3：存在未被覆盖的真实增量时，产出符合 STANDARDS-CHANGE.md 提案头与九项结构的 DRAFT 提案，写明建议归属（design-system 或 data-warehouse 域）。
4. AC-4：剥离 v1 环境绑定（静态 IP、具体文件名、具体业务表名、MQ 事件名、组件名、容器类名等），保留可迁移规则。
5. AC-5：py -3 .agents/tools/verify_agents.py 退出码 0（记录基线与写入后结果）。
6. AC-6：不做 git 写操作、不删文件、不触碰本目录以外文件。

## 输入摘要

### 必读文件（v2 仓库，均已完整读取）

- AGENTS.md：项目技术栈基线、Agent 执行体系、协作与禁令。
- docs/agents/v1-docs-absorption/README.md 第 2 节：上一轮判定——CHART_DESIGN 有增量（图表配色、轴、图例），后续并入 design-system 或 SC-003；DATA_VIZ 大部分已入 SC-001/SC-003，本轮核残留。
- docs/standards/data-warehouse/：STANDARD.md（领域总则，含 SPEC-DATA-DICTIONARY-01～08）、data-warehouse.md（SPEC-DATA-WAREHOUSE-01～14）、data-dictionary.md（SPEC-DATA-DICTIONARY-01～08 细则）。
- docs/agents/v1-docs-absorption/proposals/ADV-12-SC-001-interaction-state-feedback.md 与 ADV-12-SC-003-data-warehouse.md：提案期 9 条 / 13 条版本；已生效正文分别演化为 9 条（一致）与 14 条（新增 SPEC-DATA-WAREHOUSE-14 数据字典）。
- docs/agents/STANDARDS-CHANGE.md：提案格式、生命周期（DRAFT → REVIEW → APPROVED → DEPRECATED）、批准绑定要求。
- agents/CONTRACT.md：执行模式、标准准入、交接与禁令。

### 覆盖面复核补充读取（v2 已生效规范）

- docs/standards/design-system/：STANDARD.md、design-tokens.md（SPEC-DESIGN-TOKENS-01～08，无图表专属条款）。
- docs/standards/interaction/：interaction-design.md（SPEC-INTERACTION-DESIGN-01～08）、state-feedback.md（SPEC-INTERACTION-STATE-FEEDBACK-01～09）。
- docs/standards/ui-ux/：ui-visual.md（SPEC-UI-VISUAL-01～08）、ux-design.md（SPEC-UX-DESIGN-01～08）、table.md / page-patterns.md / accessibility.md（关键词核对）。
- docs/standards/performance/STANDARD.md：PERF-01～10，无前端图表渲染性能条款。
- docs/standards/frontend/vue-development.md：SPEC-VUE-DEVELOPMENT-06（监听与异步清理）为唯一相邻条款。
- 全库关键词扫描：图表、ECharts、chart、色板、序列色、坐标轴、图例、折线、柱状、环形、饼、3D、resize、dispose、采样、聚合、双 Y、双轴、语义色、状态色、空态、占位、Tooltip。

### 输入源（v1 仓库，严格只读）

- C:/Users/Administrator/IdeaProjects4/ai-demo/docs/02-design/CHART_DESIGN.md（CHT-01～05，v1.0 2026-11-16）
- C:/Users/Administrator/IdeaProjects4/ai-demo/docs/03-interaction/DATA_VIZ_INTERACTION.md（VIX-01～05，v1.0 2026-11-18）
- 参考：docs/03-interaction/INTERACTION_STANDARDS.md 的 UXP-10/11 原文（用于核对 VIX-04 与 SC-001 吸收边界）

### 上轮结论预置

- SC-003（已生效 SPEC-DATA-WAREHOUSE）吸收 VIX-01 → DW-12、VIX-02 → DW-11、BIE-03/04 → DW-13。
- SC-001（已生效 SPEC-INTERACTION-STATE-FEEDBACK）吸收 VIX-03 → ISF-07。
- README 第 2 节未对 CHT-01～05 与 VIX-04/05 给出已生效去向，本轮重点。

## 边界与约束

- v2 已批准规范（docs/standards/** 全部 APPROVED 文件、catalog.json、index.json、批准记录）一律不修改；只出 DRAFT 提案。
- 不做 git 写操作；不删文件；不触碰 docs/agents/v1-docs-absorption-round2/adv-29/ 以外任何路径。
- v1 仓库只读；不回写。
- 提案不自行登记 proposal_id 编号，留待主控登记；不创建 Jira 单、不改 Jira 状态。
- 全部交付物使用中文。
