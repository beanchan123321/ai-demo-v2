---
topic: enterprise-hub-positioning
conclusion: ai-demo-v2 项目定位为企业智能中枢（Enterprise Intelligence Hub），六大能力为数据治理、数据分析、知识管理、AI 决策、智能监控、自动化执行；全 Agent 共享此 context，唯一定义在根 AGENTS.md「项目定位」段
source: Bean 2026-11-22 明确指令，已固化进 AGENTS.md / agents/CONTRACT.md 0.1 / SHARED-CONTEXT / agents/README / 13 份 .codex/agents TOML（批准记录 ADV-12-approved.json 2026-11-22 定位扩展）
last_verified: 2026-11-22
class: pattern
---

# 项目定位：企业智能中枢（Enterprise Intelligence Hub）

## 现状

- 2026-11-22 前 AGENTS.md 只有技术栈与协作约定，没有全项目定位口径；各 Agent 依据各自 runbook 工作，缺统一「为什么做」的锚点。

## 结论

- Bean 给定定位：ai-demo-v2 是**企业智能中枢（Enterprise Intelligence Hub）**，面向企业统一建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力的综合智能平台。
- 注入点五层：根 AGENTS.md「项目定位」段（唯一口径）→ agents/CONTRACT.md 0.1 定位锚点 → docs/agents/SHARED-CONTEXT.md（context 快照继承）→ agents/README.md（含执行模式接包核对）→ 13 份 .codex/agents/*.toml 定位行（首段注入）。
- 使用规则：任一任务接包先回答「产出服务六大能力中的哪一项」；衍生文档与定位描述冲突时以根 AGENTS.md 为准，不另设第二口径。

## 复用条件

- 任何 ai-demo-v2 需求拆解、方案评审、验收判断都可直接引用本口径；后续新增 Agent 或改写 TOML 时保留定位行；Jira/Notion 恢复后按 LOCAL-20261122-POSITIONING 的 sync_todo 补建 ADV-74 下任務。
