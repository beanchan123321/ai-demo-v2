# Jira ADV 建单受托人默认规则（TM09）

- 结论：创建/更新 ADV 工单必须显式设置受托人（assignee）；用户未明确指定执行人时，默认指派给当前创建者本人（Bean 账号），不得留空或依赖系统自动规则。
- 依据：SPEC-TASK-MANAGEMENT-09（docs/standards/orchestration/task-management.md v1.1.0，批准记录 ADV-12-APPROVAL-20261121-TM09，见 docs/agents/approvals/ADV-12-approved.json）。
- 实操要点：createJiraIssue 需携带 assignee 字段（lookupJiraAccountId 可查账号 ID）；改派用 editJiraIssue；发现存量无主工单要补指派，不能放任。
- 背景：2026-11-21 Bean 发现 Jira 建单常漏设受托人，明确要求固化进规则；同步动作包括 catalog/校验基线升到 70 规范/577 条、AGENTS.md Jira 节补充默认指派说明。
