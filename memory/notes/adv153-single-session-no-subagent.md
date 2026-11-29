# 单会话执行：双端禁用子 Agent（ADV-153）

- 日期：2026-11-29
- 结论：双端（Codex + Antigravity）全量禁用子 Agent；13 个执行单元降级为主会话按 SPEC-ROUTING-MATRIX 逐文件归属后切换的「角色指令库」，唯一角色执行依据 = `agents/runbooks/<unit>.md`。写域红线、GitNexus 图谱门禁、Jira/Notion 义务、独立复核纪律全部保留。

## 现状

Bean 发现 Antigravity 自定义 Agent 按 4 倍配额计费（官方 issue #1890 口径），且多 Agent 并发会压垮 zcode LLM 网关（历史 504）。决策链：先选方案 A → 再说「codex也不应该使用agent，和反重力一致，因为多agent会导致api顶不住并发」→「还是区分吧」→ 立即改口「还是不区分」→ 补充「13 个 agent 的 toml 和 md 也都不要了」。

## 根因

多 Agent 并发请求会压垮 zcode LLM 网关（历史 504）；Antigravity 子 Agent 有 4 倍计费。Codex subagents 同理有并发压力，因此不区分工具全量禁用。

## 落地内容

- 删除 `.codex/agents/*.toml`（13 份）、`.agent/agents/*.md`（13 份）、`.agent/tools/sync_antigravity_agents.py`。
- agents/registry.json 删 13 个 config 键，runtime_loading 全部改 SINGLE_SESSION_ROLE_SWITCH；agents/tools/registry.json 的 system-verify/design-verify inputs 移除 `.codex/agents/**` 白名单条目。
- 校验器 .agent/tools/validate_design.py：删 TOML 检查、加「config 键存在即 FAIL」守卫、manual executable contract 改为 ADV-153 + runbook + 批准记录路径校验。
- 规范收口：SPEC-AGENT-DISPATCH 升 1.2.0（DISPATCH-01 单会话角色切换、DISPATCH-02 禁 spawn）、SPEC-ROUTING-MATRIX 升 1.1.0（ROUTE-02 跨写域先任务包再切角色）、STD-ORCHESTRATION 升 1.2.5；catalog/index/ADV-12-approved.json 同步，40 资产哈希轮换（旧值进 previous_sha256），TOML 资产条目删除（217→204）。
- AGENT-MATRIX.md 删 `.codex/agents/**` 写域；ACTIVATION.md 第 1 条改 ADV-153 口径；AGENTS.md/CONTRACT/README/runbooks/plans 同步。

## 复用条件

- 后续跨写域工作一律「任务包 → 主会话按 SPEC-ROUTING-MATRIX 归属 → 切对应 runbook 执行」，不再 spawn；交付摘要不得出现子 Agent 记录（SPEC-AGENT-DISPATCH-02 核验方法）。
- verify_agents 通过 runbook 轮换后 1819 项全绿；GitNexus CLI run.cjs 在并发下有 pnpm dlx EPERM/哈希竞态，detect-changes 用 MCP 服务优先。
- 治理配置批次的 route-audit：以任务真实交付物清单为准（93 个 git status 项含 13 个已删 TOML、18 个 Bean 存量业务改动与 sonar-project.properties 等噪音，剔除后 43 项全 MAPPED 0 违规）。
