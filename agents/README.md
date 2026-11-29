# 13 执行单元角色体系

本批状态 APPROVED，Bean已批准并要求立即生效。以任务和证据组织执行，共享工具、规范、上下文和交接协议；每次只选择所需单元。2026-11-29（ADV-153）起双端禁用子 Agent：13 个单元为主会话按 SPEC-ROUTING-MATRIX 逐文件归属后切换执行的角色指令库（唯一执行依据=agents/runbooks/<unit>.md），不再使用 .codex/agents/*.toml 或 .agent/agents/*.md 实例化配置。

项目定位：ai-demo-v2 是**企业智能中枢（Enterprise Intelligence Hub）**——面向企业统一建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力的综合智能平台；13 个单元共享此 context，唯一定义见根 AGENTS.md「项目定位」段。

入口：[工作契约](CONTRACT.md) · [生效说明](ACTIVATION.md) · [工具手册](tools/MANUAL.md) · [规范资产](../docs/standards/README.md) · [Draw.io 技能](../.agent/skills/drawio-skill/SKILL.md) · [Workflow](../docs/workflows/README.md) · [协作图](../docs/agents/COLLABORATION.md) · [交付报告](../docs/agents/DELIVERY.md) · [批准记录](../docs/agents/approvals/ADV-12-approved.json)。

| 执行单元 | 角色手册（唯一执行依据） | 独立规划 | 规范细则 |
| --- | --- | --- | --- | --- |
| Main Orchestrator | [手册](runbooks/main-orchestrator.md) | [规划](../docs/agents/plans/01-main-orchestrator.md) | 6 |
| Requirements | [手册](runbooks/product-manager.md) | [规划](../docs/agents/plans/02-requirements.md) | 6 |
| Architecture | [手册](runbooks/solution-architect.md) | [规划](../docs/agents/plans/03-architecture.md) | 6 |
| Design | [手册](runbooks/ui-ux-designer.md) | [规划](../docs/agents/plans/04-design.md) | 12 |
| Backend | [手册](runbooks/java-developer.md) | [规划](../docs/agents/plans/05-backend.md) | 5 |
| Frontend | [手册](runbooks/vue-developer.md) | [规划](../docs/agents/plans/06-frontend.md) | 6 |
| Code Quality | [手册](runbooks/code-reviewer.md) | [规划](../docs/agents/plans/07-code-quality.md) | 4 |
| AI Test | [手册](runbooks/ai-test-engineer.md) | [规划](../docs/agents/plans/08-ai-test.md) | 7 |
| Security | [手册](runbooks/security-engineer.md) | [规划](../docs/agents/plans/09-security.md) | 9 |
| DevOps | [手册](runbooks/devops-engineer.md) | [规划](../docs/agents/plans/10-devops.md) | 6 |
| Documentation | [手册](runbooks/tech-writer.md) | [规划](../docs/agents/plans/11-documentation.md) | 5 |
| Acceptance | [手册](runbooks/acceptance.md) | [规划](../docs/agents/plans/12-acceptance.md) | 5 |
| Data Engineer | [手册](runbooks/data-engineer.md) | [规划](../docs/agents/plans/13-data-engineer.md) | 2 |

本地契约与规范立即适用；2026-11-29（ADV-153）起不再存在 Agent 实例化配置，主会话按角色手册切换执行。文件验证只证明设计资产一致，全部角色运行能力仍需未来对应任务实测。旧 controller / independent_acceptance 兼容入口保留，不作为额外角色数量。

## 执行模式

默认按 `STANDARD` 执行。单文件文档、配置和小范围可逆修复使用 `QUICK`：读取相关文件、修改、做一项针对性检查后交付。普通代码、设计和测试使用 `STANDARD`：项目检查、适用规范、实现、针对性验证和简短交付。架构、权限、安全、数据库、生产、跨模块或不可逆改动使用 `FULL`：任务包、依赖调度、完整证据、独立验收和文档同步。主控按影响面选择，不因有12个单元就全部启动。任一模式接包先核对任务产出服务企业智能中枢六大能力（数据治理、数据分析、知识管理、AI 决策、智能监控、自动化执行）中的哪一项。

