# 规范治理与提案经验（ADV-12 体系）

最近更新：2026-11-21

一句话摘要：65 份细则 + 18 份领域总则（1.0.0 APPROVED，544 条规则）已生效，任何单元可提案改进；APPROVED 实质修改必须建立新 DRAFT，不能静默改正文。

## 核心结论

- 规模口径：13 个规划对象、65 项独立完整规范、544 条可核验规则（ADV-12 原批 59 项/472 条 + 2026-11-21 扩展 6 项/72 条）；65 份细则与 18 份领域总则均为 1.0.0 APPROVED（docs/standards/README.md、docs/standards/LIFECYCLE.md）。
- 生命周期：DRAFT → REVIEW → APPROVED → DEPRECATED，REVIEW 可退回 DRAFT；APPROVED 的实质修改建立新 DRAFT 版本，旧正式版在替代批准前继续生效，不静默改正文或只改摘要（docs/standards/LIFECYCLE.md）。
- 提案入口：任何 Agent 在自身获准报告目录提出 proposal，内容须含现行规则、实际问题证据、完整建议、正反例、执行/验证和迁移影响；领域 owner 协调，主控指定唯一正文写者，受影响者与独立者复核，Bean 或指定审批人统一批准；提案权不等于他域文件写权（docs/standards/LIFECYCLE.md）。
- 提案落盘结构参考 docs/agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md 的 frontmatter 字段：proposal_id / status / source_agent / task_id / standard_id / kind / current_version / source_docs / problem / evidence / impact / verification / migration / owner_review / approval。
- 批准记录要件：approved_by、真实 source、approved_at、scope、最终 sha256、前状态与影响；用户发言原始时间未知时明确注明（docs/standards/LIFECYCLE.md；现有记录 docs/agents/approvals/ADV-12-approved.json）。
- 校验命令：py -3 .agents/tools/verify_agents.py；它只证明设计文件结构/引用一致，不代表业务、UI、安全或性能实测通过（docs/standards/README.md 校验段）。

## 关键决定

- v1 已拍板结论只作历史口径参考；v2 生效口径以 docs/quality/DECISIONS.md 为准，两者不一致按 v2 执行，且不修改 v1 文档（AGENTS.md 参考来源段）。
- 缺规范须实际生成九项内容和可执行示例，不只给建议；DEPRECATED 保留替代 ID/版本、原因、影响与迁移期限，不静默删除（docs/standards/LIFECYCLE.md）。
- index/catalog 与正文 id/status/version/owner 必须一致；批准摘要与内容不匹配则旧批准不适用当前内容（docs/standards/LIFECYCLE.md）。
- 跨域不重复定义：跨领域重复概念只引用对应责任规范、不产生相反阈值；SC-007 的做法是对既有权威规则（SPEC-UI-VISUAL-04/05/06、SPEC-COMPONENT-LIBRARY-05、SPEC-RESPONSIVE-DESIGN-04）写显式分工声明，只补真增量（docs/standards/orchestration/agent-dispatch.md 第 9 节、docs/agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md）。

## 易错点

- 数量口径漂移：docs/agents/DELIVERY.md 写"59 份细则、17 领域总则、472 条规则"，是 2026-11-21 扩展前的口径；当前 65/18/544 以 docs/standards/README.md 与 docs/standards/LIFECYCLE.md 为准。
- 总则清单同步缺口：docs/standards/README.md 领域总则链接列表未列 data-warehouse 总则（列表 17 项），而 LIFECYCLE.md 口径为 18 份总则（含 2026-11-21 新增 data-warehouse 领域）；引用总则数量以 LIFECYCLE.md 为准。
- 把"设计静态校验通过"当成业务实测通过：结构/引用校验只证明设计文件一致（docs/standards/README.md 校验段）。
- 直接改 APPROVED 正文或只改摘要：违反生命周期，须建新 DRAFT 走 standards-change-proposal（docs/standards/LIFECYCLE.md、docs/agents/STANDARDS-CHANGE.md）。
- SPEC-AGENT-DISPATCH-02 红线：只有用户或适用 AGENTS/Skill 明确允许时才 spawn 子单元，不把工具存在当委派授权（docs/standards/orchestration/agent-dispatch.md）。

## 相关文件

- [docs/standards/README.md](../../standards/README.md)
- [docs/standards/LIFECYCLE.md](../../standards/LIFECYCLE.md)
- [docs/agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md](../../agents/design-system-gap/proposals/ADV-12-SC-007-ui-accessibility.md)
- [docs/standards/orchestration/agent-dispatch.md](../../standards/orchestration/agent-dispatch.md)
- [docs/agents/approvals/ADV-12-approved.json](../../agents/approvals/ADV-12-approved.json)
- [AGENTS.md](../../../AGENTS.md)

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
