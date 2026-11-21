# 未完成事项与待审提案清单

最近更新：2026-11-21

一句话摘要：截至 2026-11-21 的跨任务未完成项与待审提案一览：规范提案审核（ADV-14/22）、运行器防御、push 授权、Notion 7.2/7.5 修订等均未关闭。

## 核心结论

- ADV-14、ADV-22 所代表的规范缺口提案审核未完成：等统一审核决策后转 APPROVED 并合入 docs/standards/ui-ux/，届时回写 Jira 状态（docs/agents/jira-sync-batch/context.md 未完成/待办段）。
- 8 个本地提交未推送，push 未授权：Git 授权仅含本地 add/commit，push/merge 需用户单独明确授权（docs/agents/jira-sync-batch/context.md、AGENTS.md Git 授权段）。
- 任务包/运行器存在待补防御：完整非对象/复杂类型防御、有效目标验证、最终统一输入摘要、资源/缓存覆盖须单独治理实现与正反例，本轮不扩大运行器能力（docs/agents/UNFINISHED.md；docs/agents 的任务包契约也注明未知字段/复杂类型严格防御仍列未完成项，见 references/task-contract.md）。
- Notion 7.2 职责矩阵与 7.5 章程仍为 10 角色版：新增角色需 TOML + 矩阵 + 章程 + 协作链路同批修订，归 owner 后续批次（docs/notes/notion-sync/sync.md NOT_RUN/遗留段）。
- Sonar 后台最终 Gate：原脚本未完整等待，需后续最小修正 ceTaskId → analysisId → Gate 并真实验证，不只看上传成功（docs/agents/UNFINISHED.md）。
- 单元真实业务能力 NOT_RUN_THIS_ACTIVATION（源文件写 12 角色，为 data_engineer 加入前口径）：将来按具体业务任务选择角色执行，参照 E2E-VALIDATION-PLAN.md 的 120 能力用例，不为覆盖数量启动业务（docs/agents/UNFINISHED.md）。
- 最终文件独立复核 NOT_RUN：ADV-12 批由主控做作者自测，未参与实现者实际读取新文件后才可称独立验收（docs/agents/UNFINISHED.md）。
- exec 输出通道异常（块边界丢失/被拒批次累积输出丢失）：判定为传输层问题非仓库缺陷，后续会话按缓解协议执行（docs/notes/agent-experience/06-exec-output-channel.md）。

## 关键决定

- 三档交付（QUICK/STANDARD/FULL）已生效：后续任务按影响面选择模式，不再默认生成完整任务包、全量工具探测或独立验收（docs/agents/UNFINISHED.md 流程复杂度行）。
- 外部文档同步保持 NOT_RUN 的部分如实标注，需要同步时基于已批准本地摘要做最小更新，不创建第二中心（docs/agents/UNFINISHED.md 外部文档同步行、docs/notes/notion-sync/sync.md）。
- 历史独立报告的具体发现保留在 acceptance/ADV-12.md，不自动认定本轮已修复或复验（docs/agents/UNFINISHED.md 结尾段）。

## 易错点

- 把"未执行"当"已完成"或反之：逐项核对状态字段（NOT_RUN / NEXT_INSTANTIATION / NOT_RUN_THIS_ACTIVATION）后再引用（docs/agents/UNFINISHED.md 状态表）。
- 本地提交授权不等于 push/merge 授权：涉及 push 需用户单独明确授权（AGENTS.md Git 授权段、docs/agents/jira-sync-batch/context.md）。
- 提案待审不等于规范生效：ADV-14/22 合入 docs/standards/ui-ux/ 前，对应规范保持 DRAFT/待审状态，不能按提案内容执行门禁（docs/agents/jira-sync-batch/context.md）。
- 不能用空 lint 或设计文件代替 UI/数据库/集成等角色能力验收（docs/agents/UNFINISHED.md UI/数据库/集成等角色能力行）。

## 待办速查表

| 事项 | 状态 | 证据 |
| --- | --- | --- |
| ADV-14 / ADV-22 规范提案审核 | 待统一审核后转 APPROVED 并合入 docs/standards/ui-ux/ | docs/agents/jira-sync-batch/context.md |
| 8 个本地提交 push | 待授权（仅本地 add/commit 已授权） | docs/agents/jira-sync-batch/context.md、AGENTS.md |
| 运行器严格类型/未知字段防御 | 待单独治理实现 | docs/agents/UNFINISHED.md |
| Notion 7.2 / 7.5 十角色版修订 | 待 owner 后续批次 | docs/notes/notion-sync/sync.md |
| Sonar 后台最终 Gate 等待修正 | 待最小修正与真实验证 | docs/agents/UNFINISHED.md |
| 各单元真实业务能力实测 | 按具体业务任务触发 | docs/agents/UNFINISHED.md |
| 经验写回机制提案 | DRAFT 待审 | docs/notes/agent-experience/04-sync-mechanisms.md |
| exec 输出通道异常 | 观察中（传输层，非仓库缺陷） | docs/notes/agent-experience/06-exec-output-channel.md |

## 相关文件

- [docs/agents/UNFINISHED.md](../../agents/UNFINISHED.md)
- [docs/agents/jira-sync-batch/context.md](../../agents/jira-sync-batch/context.md)
- [docs/notes/notion-sync/sync.md](../notion-sync/sync.md)
- [docs/agents/DELIVERY.md](../../agents/DELIVERY.md)
- [references/task-contract.md](../../../references/task-contract.md)

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
