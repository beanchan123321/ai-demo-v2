# Jira / Notion 同步机制经验

最近更新：2026-11-21

一句话摘要：Jira 按 2026-11-21 拍板口径同步（无 Epic 必立、零散归 ADV-24、完成即回写），Notion 按批次台账追加并如实记 NOT_RUN；任务结束的经验写回机制以 DRAFT 提案形式记录于本文。

## 核心结论

- Jira 需要同步：可独立验收的工程产出（服务/模块迁移、功能实现、缺陷修复、质量门禁、基础设施变更）与跨会话治理批次（规范提案、体系搭建、流程变更）；不需要：会话内探索、临时脚本、纯讨论结论（docs/agents/jira-sync/RULES.md）。
- 结构与粒度：一个服务/模块/治理主题一条任务，同类多模块拆多条（如迁移四件套 = ADV-17~21）；统筹类建 Epic，现有 ADV-15（迁移类）、ADV-16（统筹类），质量与工具链历史归 ADV-2。
- 无 Epic 必立：任何工作在 Jira 落单前必须先确认所属 Epic，没有就新建；零散工作挂 ADV-24「其他」，同类工作批量出现时必须升级为独立 Epic 并迁移相关任务，ADV-24 不做无限堆积的杂物间（docs/agents/jira-sync/RULES.md 第二批增补）。
- 时点与证据：开工建单并挂正确 Epic，完成立即回写状态，完成时在描述或评论留 commit、文件规模等证据；仓库完成不等于 Jira 完成，状态未回写视为交接未完成（docs/agents/jira-sync/RULES.md）。
- Notion：按批次追加 docs/notes/notion-sync/sync.md 台账，未调用记 NOT_RUN，不伪称已同步；2026-11-21 批次完成 8 个页面更新（主页 07 区 10→13 单元、02~08 各区索引与决策补行），机制文件为 docs/guides/notion-sync-guide.md、docs/notes/notion-sync/files.json、.agents/tools/sync_notion_manifest.py（docs/notes/notion-sync/sync.md）。
- Notion 是项目唯一文档中心（AGENTS.md 指定页面），不建第二中心；同步采用最小定点更新并保留子页（documentation-sync 技能第 5 步、docs/notes/notion-sync/sync.md）。

## 关键决定

- Jira 同步口径由 Bean 2026-11-21 拍板，生效范围 ai-demo-v2 全部 Agent 单元；起因是 ADV-13 迁移完成后未回写状态且粒度过粗（docs/agents/jira-sync/RULES.md 开头）。
- 第二批口径升级：用户口径升级为"无 Epic 必立、零散进其他"，新建 ADV-24，ADV-12/14/23 补挂 ADV-16、ADV-13 补挂 ADV-15（docs/agents/jira-sync-batch/context.md 第二批）。
- 仓库文档是同步口径的单一事实源：Jira 口径在 docs/agents/jira-sync/RULES.md，Notion 流程在 docs/guides/notion-sync-guide.md。

## 经验写回机制提案（AC-EXP-3，DRAFT 待审）

---

proposal_id: ADV-16-EXPSYNC-WRITEBACK

status: DRAFT

source_agent: tech_writer

task_id: ADV-16-EXPSYNC

kind: 新增机制提案（经验库写回流程；不修改任何 APPROVED 规范正文）

problem: 各单元任务中的可复用结论、决定与易错点散落在各任务 context 与交付报告里，无统一切口，后续单元接手需重新踩坑。

evidence: docs/agents/jira-sync-batch/context.md、docs/agents/DELIVERY.md、docs/agents/UNFINISHED.md 等分散记录；本任务 ADV-16-EXPSYNC 首批沉淀于 docs/notes/agent-experience/。

proposal: 建立任务结束写回机制——

- 写回时机：交付前（任务报告发出、Jira 状态回写之前完成写回）。
- 责任单元：各执行单元自行写回自己任务产出的经验；tech_writer 维护经验库结构与 README 索引。
- 最小内容：核心结论、关键决定（含来源/批准口径）、易错点（附证据文件相对路径）、相关文件链接。
- 落点：docs/notes/agent-experience/ 对应主题文件，并同步更新 README.md 索引；同一文件同一时刻一个写者，索引串行更新。
- 边界：只沉淀经验笔记；涉及规范正文改动的走 standards-change-proposal 流程（docs/agents/STANDARDS-CHANGE.md、docs/standards/LIFECYCLE.md），不直接修改 APPROVED 规范。

verification: 后续任务交付物包含对应主题文件更新与 README 索引同步记录；独立复核时核对写回内容与原始证据一致。

migration: 批准后由 main_orchestrator 在任务交接流程（任务包契约或调度 Workflow 的提醒位）加入一行写回提醒；本提案自身不改任何 APPROVED 文件，相关文件修订另行提案批准。

owner_review: 待 main_orchestrator 复核

approval: null

---

## 易错点

- 仓库完成不等于 Jira 完成：状态未回写视为交接未完成（docs/agents/jira-sync/RULES.md 时点与证据段）。
- ADV-24 不是杂物间：同类工作批量出现必须升级为独立 Epic 并迁移任务（docs/agents/jira-sync/RULES.md 零散工作段）。
- 远端失败要如实记录：Notion MCP 曾出现 2 次 Transport send error（网络），恢复后完成；未调用记 NOT_RUN，不伪称已同步（docs/notes/notion-sync/sync.md NOT_RUN/遗留段）。
- Notion 区页修订要成批：7.2 职责矩阵与 7.5 章程仍为 10 角色版，新增角色需 TOML + 矩阵 + 章程 + 协作链路同批修订，不能只改单页（docs/notes/notion-sync/sync.md）。
- 提案 DRAFT 不等于生效：写回机制在批准前只是建议，各单元不因本提案自动新增义务。

## 相关文件

- [docs/agents/jira-sync/RULES.md](../../agents/jira-sync/RULES.md)
- [docs/agents/jira-sync-batch/context.md](../../agents/jira-sync-batch/context.md)
- [docs/notes/notion-sync/sync.md](../notion-sync/sync.md)
- [docs/guides/notion-sync-guide.md](../../guides/notion-sync-guide.md)
- [docs/standards/LIFECYCLE.md](../../standards/LIFECYCLE.md)
- [docs/agents/STANDARDS-CHANGE.md](../../agents/STANDARDS-CHANGE.md)

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
