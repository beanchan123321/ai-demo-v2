---
topic: jira-assignee-default
conclusion: ADV 建单/改单必须显式设置受托人；用户未指定时默认指派给当前创建者本人（Bean 账号），不得留空
source: Bean 2026-11-21 明确指令，固化进 SPEC-TASK-MANAGEMENT-09（ADV-12-APPROVAL-20261121-TM09）
last_verified: 2026-11-21
class: pattern
---

# Jira ADV 建单受托人默认规则（TM09）

## 现状

- 2026-11-21 前仓库规范对 Jira 建单只有查重要求（SPEC-TASK-MANAGEMENT-01），没有受托人字段约束；Atlassian Rovo 的 createJiraIssue 不带 assignee 时工单落到默认无主状态。

## 根因

- 建单流程把"指派"当成可选项，Agent 与人建单时都容易跳过；无显式规则时系统不会自动补创建者为受托人。

## 结论

- SPEC-TASK-MANAGEMENT-09（v1.1.0）：创建/更新 ADV 工单必须显式设置受托人；用户未明确指定执行人时默认当前创建者（Bean 账号）；核验标准是工单 assignee 为非空具体账号。
- AGENTS.md Jira 节已同步写入该默认规则，Agent 建单前不需要再问；存量无主工单发现后应补指派。
- 工具映射：createJiraIssue 带 assignee（accountId 可用 lookupJiraAccountId 查）；改派用 editJiraIssue。

## 复用条件

- 任何为 ai-demo-v2 建/改 ADV 工单的任务；若 Bean 明确指定他人执行，以指令为准覆盖默认。
