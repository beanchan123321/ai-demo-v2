# PROP-20261206-AGENT-CLOSED-STATE-01 治理工具关闭态规范提案

- proposal_id: PROP-20261206-AGENT-CLOSED-STATE-01
- 来源任务: ADV-238（B8 治理工具关闭态，父单 ADV-78；Bean 指令「按你计划，记得不要硬编码在程序」「完成后一步步完成所有整改」）
- 提出角色: main_orchestrator（提案权不等于他域写权）
- 建议领域: orchestration（SPEC-TASK-MANAGEMENT，owner main_orchestrator）
- 现行规范状态: SPEC-TASK-MANAGEMENT 1.8.0 APPROVED；STD-ORCHESTRATION 1.2.6 APPROVED
- 状态: DRAFT（未批准；规范正文未改，本提案与已落地校验器行为待 Bean 审批后合并）

## 1. 现行规则

| 规则 | 内容 | 出处 |
| --- | --- | --- |
| SPEC-TASK-MANAGEMENT-06 | READY→RUNNING→NEEDS_REVIEW→PASS；失败可 FAIL/BLOCKED | docs/standards/orchestration/task-management.md |
| SPEC-TASK-MANAGEMENT-14 | 业务写域或 `cross_role: true` 必须有 `phase0`，`status=IN_PROGRESS`，缺失/伪造/非进行中一律拒绝 | 同上 |
| SPEC-TASK-MANAGEMENT-15 | 开工前写 `agents/tasks/.active-task.json`，完成后流转 Done 并清理 | 同上 |

## 2. 实际证据（问题所在）

1. **终态包无法合法表达**：SPEC-TASK-MANAGEMENT-14 只承认 `status=IN_PROGRESS`，而 SPEC-TASK-MANAGEMENT-15 要求完成后清理 `.active-task.json`。两个规则合起来，任何已交付的业务任务包在 `status=PASS` 后必然校验失败，只能靠删除任务包或保留脏指针规避。ADV-237、ADV-236 等批次收尾时都遇到同一冲突。
2. **跨写域只能拆包**：`scope.write` 按 `to` 单元的写域整体校验，一个后端包顺带改一个前端页面就必须拆成两个包、两次 Phase 0、两次流转；拆包后 `conflicts()` 又会把同目录并发写判为冲突，实际不可执行。
3. **前端缺验证命令**：`agents/tools/registry.json` 的 `npm` 工具 `commands` 为空，任何前端任务包都无法声明构建验证，只能写「未登记」的裸命令。

## 3. 问题影响

关闭态冲突会让「合规收尾」与「校验通过」二选一，实际结果是任务包状态长期停在 RUNNING，交付记录不可信；跨写域拆包把一次小改动放大成两套单据与两次门禁，反过来诱导跳过流程；前端缺 `web-build` 使「构建通过」无法进入 AC 证据链。

## 4. 建议文本（候选条款）

### 4.1 修订 SPEC-TASK-MANAGEMENT-14（增补关闭态例外）

> 任务包 `status` 进入终态（`PASS` / `FAIL` / `BLOCKED` / `NOT_APPLICABLE`）时，`phase0.status` 必须为 `DONE`，且不再要求 `agents/tasks/.active-task.json` 指向该任务；终态包是交付记录，**不构成写入授权**——`.codex/hooks/phase0_guard.mjs` 仍只对 `READY`/`RUNNING` 且 `phase0.status=IN_PROGRESS` 的包放行。活跃包（`READY`/`RUNNING`）仍要求 `phase0.status=IN_PROGRESS` 与匹配的 active 指针。

### 4.2 新增 SPEC-TASK-MANAGEMENT-16（跨写域单包表达）

> 跨写域变更可在单任务包内用 `scope.write_by_unit` 表达：键为执行单元 id，值为该单元负责的具体文件列表。约束四条：① 每个委派路径必须同时出现在 `scope.write`；② 必须匹配该单元在 `agents/registry.json` 的 `write` 模式；③ 必须声明 `cross_role: true`；④ `scope.forbidden` 与 `protected` 优先于委派，命中即拒绝。未声明 `write_by_unit` 时按原规则校验 `to` 单元所有权。

### 4.3 工具登记（非规范条款，随本提案备案）

> `agents/tools/registry.json` 的 `npm` 工具登记 `web-build`（`npm --prefix web run build`），挂载 `vue_developer`；其他单元执行该命令应被 `receiver cannot execute command` 拒绝。

### 4.4 机器可读契约同步（`agents/task-packet.schema.json`）

> Schema 必须与校验器表达同一合同，不允许出现「校验器放行、Schema 拒绝」：① `phase0.status` 允许 `IN_PROGRESS` 与 `DONE` 两值，并按任务包 `status` 分支——终态强制 `DONE`、其余强制 `IN_PROGRESS`；② 声明 `scope.write_by_unit` 为「单元 id → 非空具体路径数组」，并强制 `cross_role: true`；③ `independent_reviewer` 仅 `execution_mode=FULL` 时必填，与校验器一致。一致性由 `quality/agent-system/test_task_packet.py::SchemaConsistencyTests` 守护。

## 5. 正反例

| 场景 | 期望 |
| --- | --- |
| 业务包 `status=PASS` + `phase0.status=DONE` + 无 active 指针 | 合法（交付记录） |
| 业务包 `status=PASS` + `phase0.status=IN_PROGRESS` | 拒绝：`phase0.status must be DONE when the packet is closed` |
| 业务包 `status=RUNNING` + `phase0.status=DONE` | 拒绝：`phase0.status must be IN_PROGRESS` |
| 委派 `web/apps/agent/src/App.vue` 给 `vue_developer`，路径在 `scope.write`，`cross_role=true` | 合法 |
| 同上但未设 `cross_role` | 拒绝：`scope.write_by_unit requires cross_role=true` |
| 同上但 `scope.forbidden` 含 `web/**` | 拒绝：`write also forbidden` |
| 委派路径给 `java_developer` 却落在 `web/**` | 拒绝：`delegated write outside java_developer ownership` |
| `to=vue_developer` 且 `verify=[web-build]` | 合法 |
| `to=java_developer` 且 `verify=[web-build]` | 拒绝：`receiver cannot execute command` |

## 6. 检查命令与预期

```powershell
py -3 -m unittest discover -s quality/agent-system -p "test_*.py" -v   # 45 项通过（含 Schema 一致性）
py -3 .agent/tools/phase0_guard_test.py                                # 20 项通过
node .agent/tools/phase0_guard.test.mjs                                # 14 项通过
node .agent/tools/policy_guard.test.mjs                                # 6 项通过
py -3 .agent/tools/task_packet.py agents/tasks/ADV-238.json            # PASS
```

## 7. 迁移风险

- 关闭态放宽只作用于 `status` 终态；`phase0_guard.mjs` 未改，业务写入仍需活跃包与活跃指针，不存在「已关闭包重新授权写入」的路径。
- `write_by_unit` 不改变 `conflicts()` 的目录级并发判定，跨写域单包仍与其他包互斥；委派路径必须具体文件，禁止 glob。
- 若后续引入 `agents/tasks/archive/`，本条款与目录方案可并存，不影响现有包。

## 8. 受影响角色与待决点

- 受影响：main_orchestrator（规范 owner）、controller（治理工具）、ai_test_engineer（回归）、solution_architect（计划文档）、acceptance（独立复核口径）。
- 待决点：① 是否接受「终态包=交付记录、不授权写入」的口径；② `write_by_unit` 是否升为规范条款，还是先作为工具能力试行一批；③ SPEC-TASK-MANAGEMENT 升 1.9.0 的批准人（默认 Bean）。
- 独立复核：未执行，本提案由实现者自检；批准前不得把提案标为 APPROVED。
