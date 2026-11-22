# PROPOSAL-TM11-20261122 · Jira 建单先检查（单元归口 Epic 路由）

- proposal_id: PROPOSAL-TM11-20261122
- 来源任务: Bean 2026-11-22 对 ADV-124/125/126 建单偏差的纠正指令（原话见批准记录 ADV-12-APPROVAL-20261122-TM11）
- 提案人/正文写者: main_orchestrator（owner: main_orchestrator，域 orchestration）
- 状态: DRAFT → Bean 会话明确批准后 APPROVED（同会话落盘）

## 当前规则

SPEC-TASK-MANAGEMENT 1.2.0 仅约束查重（-01）、受托人（-09）与 Jira-first 流程（-10）；「挂接大型工作」未规定挂到哪张 Epic，执行者可自行新建 Epic，导致同一单元出现多个并行归口。

## 实际失败证据（2026-11-22）

- ADV-83 描述明确「本单元所有工作在本 Epic 下以任務记录，标签 unit-devops_engineer」，但主控建 ADV-125 时未检查归口，另建 ADV-124 大型工作并挂其下。
- ADV-126（tech_writer 工作）一度误挂 ADV-124；tech_writer 归口为 ADV-84（大型工作 · 文档维护 Documentation，label unit-tech_writer）。
- 修正动作：ADV-125 移挂 ADV-83+补标签；ADV-126 移挂 ADV-84+补标签；ADV-124 流转完成并备注为重复归口，不删单留痕。

## 问题影响

单元工作分散在多个 Epic，按单元/标签聚合视图失真；后续执行单元接包时无法通过归口 Epic 找到本单元全部任務，违反 Jira-first 的可追踪目标。

## 建议文本（SPEC-TASK-MANAGEMENT-11，MUST）

requirement: 建单或挂接前必须先做单元路由检查：先定位执行单元的归口大型工作（summary 含「大型工作 ·」且 label 含 unit-<unit_id>，如 devops_engineer→ADV-83、tech_writer→ADV-84；无对应归口时暂挂 ADV-87 其他归口），再执行查重、建任務、设显式受托人并加 unit-<unit_id> 标签；不得为已在归口 Epic 管辖的工作新建重复大型工作；归口缺失或歧义时报告主控裁决，不自行另建。
verification: 新任務 parent 为该单元归口 Epic key 且 label 含 unit-<unit_id>；任务包/交付记录含路由检查证据（归口 Epic key、查重结果、受托人）。

## 正反例

- 正例：devops 任务接包 → 查 ADV-83 归口 → 在其下查重建任務 → assignee+unit-devops_engineer → 流转进行中。
- 反例（本次失败）：直接新建 ADV-124 大型工作挂任務，归口检查缺失，单元聚合视图分叉。

## 检查命令与预期

- `py -3 .agents/tools/verify_agents.py`：不新增失败（基线含 5 个在途数据仓失败，与本提案无关，移开本任务产物复跑一致）。
- Jira 侧抽验：ADV-125 parent=ADV-83、ADV-126 parent=ADV-84，两单 label 含对应 unit- 标签。

## 迁移风险与受影响角色

- 风险：归口 Epic 清单需要维护（单元↔Epic 映射）；新增单元时必须先建归口 Epic 再接单。
- 受影响角色：main_orchestrator（建单入口）、13 执行单元（接包自查）；对交付物内容零影响。

## 待决点

- 无（Bean 2026-11-22 会话内明确批准，同会话落盘为 1.3.0 APPROVED；批准来源与 SHA256 记录于 docs/agents/approvals/ADV-12-approved.json）。
