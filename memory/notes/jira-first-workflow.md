# Jira-first 工作流：大型任务先建单再开工

- 日期：2026-11-21 · 记录人：main_orchestrator · 来源：Bean 明确指示

## 规则

- 任何进入执行的 ai-demo-v2 工作安排，必须先在 ADV（beanchan123321.atlassian.net，cloud id a2a12af0-0e85-4c0d-b937-68897004320a）建任务再开工：先建大型任务（大型工作/Epic），再按可交付粒度拆具体子任务（任務/Subtask），然后把进行中的工作挂到对应子任务上。
- Jira MCP（atlassian rovo）createJiraIssue 用扁平参数：cloudId / projectKey / issueTypeName（中文名：大型工作、任務、故事、漏洞、Subtask）/ summary / description / parent；parent 传父 issue 的 key 字符串。
- 团队管理型项目的 Subtask 挂 Epic 会报「請選取有效的父系議題」；改用「任務」类型 + parent=Epic key 可成功挂接。
- 状态流转规则（2026-11-21 Bean 修正）：创建时默认待办；实际开工时将 issue 流转到「进行中」；完成时流转「完成」。新增状态后 getTransitionsForJiraIssue 会返回对应 transition id，用 transitionJiraIssue 执行。
- transitionJiraIssue 参数：{ cloudId, issueIdOrKey, transition: { id: "<transitionId>" } }，transition 必须是对象形式，传字符串会报 Expected object。
- 2026-11-21 Bean 再次强调并已落为 SPEC-TASK-MANAGEMENT-10：不只是主控，13个执行单元每个人都一样——干活前先建/挂 Jira（大型工作Epic+具体任務+父单+显式受托人），开工流转「进行中」，完成流转「完成」；禁止无单开工或只在本地偷偷干。工单key写入任务包/交付记录。
- 建单时必须显式指定 assignee；用户未指定负责人时默认指派给创建者本人账户（SPEC-TASK-MANAGEMENT-09，2026-11-21 生效）。创建者 account_id：712020:d3821666-cb63-488f-9775-c6fc57c79a7b（beanchan）。
- createJiraIssue 直接支持 assignee: { accountId } 字段（2026-11-21 实测），无需二次 editJiraIssue。
- 2026-11-22 Atlassian MCP 迁移到 v2 端点（mcp.atlassian.com/v2/mcp）后参数格式变更（实测）：createJiraIssue 用 issueType（字符串）+ assignee 直接传 accountId 字符串；editJiraIssue 的 parent/assignee 必须包在 fields 对象里且 assignee 用 { accountId } 对象（字符串格式会被静默丢弃）；transitionJiraIssue 用 transitionId 字符串（旧 transition:{id} 对象报 RESOLUTION_UNAVAILABLE）；searchJiraIssuesUsingJql 结果在返回 JSON 的 data 字段下且超过 50 条要用 nextPageToken 分页。旧 v1/authv2 端点凭据过期后需重新 OAuth 授权（codex mcp login atlassian-rovo 生成链接）。
- 执行单元分类体系（2026-11-22 Bean 指示，同日项目清空后重建定版）：13 单元归口 Epic 为 ADV-74~86、其他=ADV-87，任務直接挂单元 Epic 并带 unit-<单元id> 标签（团队管理型项目拒绝 Epic 嵌套 Epic，标签是单元维度唯一检索口径）；历史原编号（ADV-1~49 及第一版重建批次）以「历史归档」任務保留溯源。对照表见 docs/agents/jira-sync/RULES.md「执行单元分类体系」。

## 案例

- ADV-35（Epic，Admin 基础模块文档补齐）→ ADV-36 代码盘点 / ADV-37 产品与需求文档 / ADV-38 技术开发文档 / ADV-39 独立验收 / ADV-40 本经验沉淀。
