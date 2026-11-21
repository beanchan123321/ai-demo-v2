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

## 案例

- ADV-35（Epic，Admin 基础模块文档补齐）→ ADV-36 代码盘点 / ADV-37 产品与需求文档 / ADV-38 技术开发文档 / ADV-39 独立验收 / ADV-40 本经验沉淀。
