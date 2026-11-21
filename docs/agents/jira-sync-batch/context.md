# Jira 回补同步批次 · 任务上下文

## 目标

回补 2026-11-20 ~ 11-21 期间已完成但未同步 Jira 的工作，确立后续同步口径。

## 关键决定

- 按用户 2026-11-21 口径：迁移类建 Epic 归口、按模块拆任务；统筹类（Agent 体系/规范治理）建 Epic 归口，不再散落。
- ADV-13 保留为历史单，描述改写为拆分归档说明，避免与新口径冲突。

## 远端变更记录（2026-11-21 执行，cloudId a2a12af0-0e85-4c0d-b937-68897004320a）

| 变更 | 对象 | 结果 |
| --- | --- | --- |
| 新建 Epic | ADV-15 V2 微服务化改造：v1 后端代码迁移 | OK |
| 新建 Epic | ADV-16 工程统筹：Agent 执行体系与规范治理 | OK |
| 新建任务（挂 ADV-15） | ADV-17 common / ADV-18 admin-api / ADV-19 admin-auth / ADV-20 admin-log / ADV-21 admin-gateway | OK，含文件规模/包结构/测试明细描述 |
| 新建任务（挂 ADV-16） | ADV-22 规范缺口提案与 v1 规范吸收落地 | OK，待办（提案审核未完成） |
| 状态回写 | ADV-17~21 -> 完成；ADV-13 -> 完成（描述改为拆分归档说明） | OK |
| 状态回写 | ADV-15 -> 完成（五个子任务全部完成） | OK |
| 评论归属 | ADV-12 补 ADV-16 归属评论（提交 2c86122/5a920bc/893ebdd/8df4633） | OK |

## 证据

- 本地提交：6e67938（迁移，346 文件）、cc25f20/3c26b4e/f54566a（规范吸收批次）。
- JQL 复核：parent = ADV-15 命中 ADV-17~21；parent = ADV-16 命中 ADV-22；ADV-15 状态完成。
- 仓库文档：同步口径落在 docs/agents/jira-sync/RULES.md（AGENTS.md 与 SHARED-CONTEXT.md 在 ADV-12 批准 SHA 基线内，本批不改动）。

## 未完成 / 待办

- ADV-14、ADV-22 所代表的提案审核：等统一审核决策后转 APPROVED 并合入 docs/standards/ui-ux/，届时回写状态。
- 8 个未推送提交待授权 push。

## 第二批（2026-11-21，用户口径升级：无 Epic 必立、零散进其他）

| 变更 | 对象 | 结果 |
| --- | --- | --- |
| 新建 Epic | ADV-24「其他（零散工作归口）」，含防堆积约束 | OK |
| 补挂载 | ADV-12 / ADV-14 / ADV-23 -> ADV-16；ADV-13 -> ADV-15（ADV-3~11 历史单按用户口径保留在 ADV-2 下） | OK，JQL 复核后无游离任务 |
| 规则更新 | docs/agents/jira-sync/RULES.md 增补"无 Epic 必立"与"零散归 ADV-24 + 升级迁移约束" | OK |

## 第三批（2026-11-21 晚，Atlassian MCP 认证恢复后统一补同步）

背景：今日 15:28~20:24 期间 Atlassian MCP 401（见 agents/tasks/LOCAL-20261121-JIRA-AUTH.json），ADV-41 三分法与 ADV-27 归口第二轮吸收做完后未能回写状态；20:24 后 Jira 恢复，本批按「先查证产物再回写」执行。

| 变更 | 对象 | 结果 |
| --- | --- | --- |
| 受托人补记（TM09） | ADV-25/26/14/16/22/23/24/41/45 -> beanchan | OK，9 单无主问题清零 |
| 状态回写 | ADV-41 -> 完成（commit 540f251，独立验收 PASS WITH NOTES） | OK |
| 状态回写+证据评论 | ADV-27（Epic 归口收口）及 ADV-28/29/30/31/32/33/34/44 -> 完成（commit 1608541，产物 docs/agents/v1-docs-absorption-round2/） | OK |
| 状态回写+证据评论 | ADV-23（Notion 欠账 8 页清偿+同步机制）、ADV-14（SC-005/006/007 转正合入，68d73ce）、ADV-22（原待办三项闭环） -> 完成 | OK |
| 进行中保留 | ADV-45（②AC 验收 Excel、③产品四要素由 adv45_finisher 补做中）、ADV-42（待独立验收签发后流转） | 完成后回写 |
