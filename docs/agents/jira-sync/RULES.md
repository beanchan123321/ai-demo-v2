# Jira 同步口径

2026-11-21 Bean 拍板。生效范围：ai-demo-v2 全部 Agent 单元。历史问题：ADV-13 迁移完成后未回写状态且粒度过粗，导致追溯困难。

## 什么需要同步 Jira

- 需要：可独立验收的工程产出（服务/模块迁移、功能实现、缺陷修复、质量门禁、基础设施变更）与跨会话治理批次（规范提案、体系搭建、流程变更）。
- 不需要：会话内探索、临时脚本、纯讨论结论。

## 结构与粒度

- 一个服务/模块/治理主题一条任务；同类多模块拆成多条。
- 统筹类工作建 Epic 归口，不散落为独立任务。主题归口随 2026-11-22 重建并入各单元 Epic 的历史归档任務，不再单列主题 Epic。
- 无 Epic 必立：任何工作在 Jira 落单前，必须先确认所属 Epic；没有对应 Epic 就新建一个（命名体现工作主题）。
- 零散工作归 ADV-87「其他」：确实零散、一次性、不值得单独立项且无对应单元归口的任务，挂 ADV-87。约束：同类工作开始批量出现时，必须升级为独立 Epic 并迁移相关任务，不做无限堆积的杂物间。

## 时点与证据

- 开工建单并挂正确 Epic；完成立即回写状态。
- 完成时在描述或评论留下 commit、文件规模等证据。
- 仓库完成不等于 Jira 完成；状态未回写视为交接未完成。

## 执行单元 Jira-first

执行单元Jira-first（SPEC-TASK-MANAGEMENT-10）：13个单元开工前先建/挂ADV单据——单元归口 Epic + 具体任務 + 显式受托人；开工「进行中」、完成「完成」；工单key进任务包/交付记录；离线保留LOCAL号与同步待办。

## 执行单元分类体系（2026-11-22 Bean 指示重建版）

按执行单元分类归口：每个 agent 只在自己单元的归口 Epic 下记录工作任务并流转状态，任務直接挂单元 Epic，分类归属同时用 `unit-<单元id>` 标签表达（团队管理型项目不支持 Epic 嵌套 Epic，标签是单元维度的唯一检索口径）。

> 2026-11-22 Bean 清空项目后重建：单元归口 Epic 为 ADV-74~87；此前全部旧单（含历史编号 ADV-1~ADV-49 与当日第一版重建批次）已删除，历史工作以「历史归档」任務形式保留原编号溯源，挂在各单元 Epic 下。

| 执行单元 | 归口 Epic | unit 标签 |
| --- | --- | --- |
| main_orchestrator | ADV-74 | `unit-main_orchestrator` |
| product_manager | ADV-75 | `unit-product_manager` |
| solution_architect | ADV-76 | `unit-solution_architect` |
| ui_ux_designer | ADV-77 | `unit-ui_ux_designer` |
| java_developer | ADV-78 | `unit-java_developer` |
| vue_developer | ADV-79 | `unit-vue_developer` |
| code_reviewer | ADV-80 | `unit-code_reviewer` |
| ai_test_engineer | ADV-81 | `unit-ai_test_engineer` |
| security_engineer | ADV-82 | `unit-security_engineer` |
| devops_engineer | ADV-83 | `unit-devops_engineer` |
| tech_writer | ADV-84 | `unit-tech_writer` |
| acceptance | ADV-85 | `unit-acceptance` |
| data_engineer | ADV-86 | `unit-data_engineer` |
| 其他（零散归口） | ADV-87 | `unit-other` |

规则：

- 单元维度检索：`labels = unit-<单元id>`；单元 Epic 下直接看任務列表。任務一律挂所属单元 Epic（parent=单元 Epic key）。
- 单元开工前：在对应单元 Epic 下建任務（labels=unit 标签，显式受托人）→ 开工流转「进行中」→ 完成流转「完成」。
- 新单元注册时：在 ADV 建单元归口 Epic（summary 格式「大型工作 · <中文名> <UnitName>（<职责>）」），Epic 自带 unit 标签，并同步更新本表与 agents/registry.json。
- 历史编号溯源：各单元 Epic 下的「历史归档」任務标题含原 ADV 编号（如「原 ADV-1~ADV-11」）；仓库 docs/agents/ 与 memory/notes/ 保留详细交付证据。
