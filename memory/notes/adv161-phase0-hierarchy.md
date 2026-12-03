---
topic: Phase 0 门禁升级为 Epic → Story → 执行 Task 强制层级
jira: ADV-161
date: 2026-12-03
status: PASS
---

# ADV-161：堵住「只建孤立 Story 就过 Phase 0」的漏洞

## 现状

ADV-157 只要求「存在覆盖目标的 phase0 任务包」，因此建一张没有父 Epic、也没有执行 Task 的 Story 就能通过门禁。实际在途的 ADV-158/159/160 三张单都没有挂父 Epic，说明单靠规范文字约束不住。

## 实现（四处同源，一处生效）

1. **规范层**：`AGENTS.md` Phase 0 改为四步——验权查重 → JQL `project = ADV AND issuetype = Epic` 定位大型工作 → 需求/跨写域在 `epic_key` 下建 Story 再按写域拆执行 Task（纯技术单写域可直接 Epic + Task）→ 按 `task_key` 流转并写 `agents/tasks/.active-task.json`。`SPEC-TASK-MANAGEMENT-15`（task-management 1.8.0）承载同一口径。
2. **Schema**：`agents/task-packet.schema.json` 的 phase0 必填 `epic_key`/`task_key`，`story_key` 允许 null；ADV 与 LOCAL 双路径各自约束 pattern。
3. **校验器**：`.agent/tools/agent_core.py` 增加 `validate_hierarchy` + `validate_active_task`，`task_key` 不得等于 `epic_key`/`story_key`，active 指针须与任务包同层级且 `status` 为 In Progress。
4. **Hook**：`.codex/hooks/phase0_guard.mjs` 是唯一注册 Hook（PreToolUse 拦 apply_patch/Edit/Write，`--git` 供 pre-commit）；`.codex/hooks/policy_guard.mjs` 退化为兼容入口，spawn 主守卫，不再维护第二套策略。

## 关键设计

- **active 指针是运行时闸门**：任务包证明「有授权」，`.active-task.json` 证明「现在正在做哪一个执行任务」。两者层级不一致即 deny，避免拿 A 任务的包去改 B 任务的代码。
- **孤立 Story 有两种形态**：`task_key == story_key`（把 Story 当执行任务）与 `task_key == epic_key`（把 Epic 当任务），都要单独拦。
- **兼容字段**：`phase0.issue_key` 保留但必须等于 `task_key`；`parent_key` 若填写须等于 `epic_key` 或 `story_key`，老任务包可平滑迁移。
- **纯治理/文档/Schema/Hook 路径不判定**，所以治理批次自身不需要 phase0 业务授权。

## 环境与外部事实（实测）

- Jira 站点状态名是繁体：`進行中` / `完成`；`transitionJiraIssue` 要用 transition id（本单 31=完成），transition 名称与目标状态名要分开看。
- 提示词里的 `ADV-2` 在本站点不存在，需求类归口实际为 `ADV-75`；写规范时用「需求归口 Epic 或对应业务 Epic」避免指向不存在的单。
- `agents/tasks/.active-task.json` 升级前是旧格式（`task_id`/`issue_key`/`task_file`），新 Hook 生效后旧格式会被判 deny；迁移时必须补齐 `epic_key`/`story_key`/`task_key` 且 `status="In Progress"`。

## 验证口径

- `node .agent/tools/phase0_guard.test.mjs` 14/14、`policy_guard.test.mjs` 6/6、`py -3 .agent/tools/phase0_guard_test.py` 19/19。
- `design-verify` 的 `phase0 guard registered` / `phase0 schema gate` / `phase0 hierarchy gate` 全 PASS，规则总数 660。
- `verify_agents.py` 剩余失败若只有工作区既有未提交文件（skills/DICTIONARY）的批准哈希不一致，属基线项，不要为了让校验变绿而刷新哈希。
