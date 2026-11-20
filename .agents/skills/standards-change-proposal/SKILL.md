---
name: standards-change-proposal
description: 任何 Agent 发现任意领域规范缺失、冲突或无法执行时，生成有证据的规范提案，交唯一正文写者和统一审核；不自行批准。
---

# 规范改进提案

1. 查 docs/standards/catalog.json、index.json 与 LIFECYCLE.md，定位当前规范 ID/版本/规则和领域 owner，查现有提案去重。所有角色都可对任何领域提案。
2. 在自己任务获准报告目录写 proposal.md：proposal_id、来源任务、当前规则、实际文件/失败证据、问题影响、建议文本、正反例、检查命令与预期、迁移风险、受影响角色和待决点。目录示例 docs/agents/<task>/proposals/<id>.md，必须先入本任务 scope.write。
3. 缺整份规范时按 docs/standards/README.md 九项内容写完整 DRAFT；新增字段 id/status/version/owner。存在 APPROVED 时另建版本草案，原版继续生效；不得直接改正式正文刷摘要。
4. 主控协调领域 owner 和受影响角色复核可落地性；指定唯一正文写者，独立者核规则可验证性。统一评审进入 REVIEW，Bean 或指定审批人明确批准后才变 APPROVED。
5. 授权整合者同步正文、catalog/index、批准来源和最终 SHA256。本批 ADV-12 已有明确批准，不重复索要；其后实质变更不能静默沿用本批批准。
6. 运行 py -3 .agents/tools/verify_agents.py 检查引用与已批准摘要；适用行为测试在实际业务任务运行。未执行写 NOT_RUN，草案验证通过不等于批准。

交付：提案、完整候选文本、影响与迁移、评审决定及证据引用；失败保留原因，冲突交主控串行协调。
