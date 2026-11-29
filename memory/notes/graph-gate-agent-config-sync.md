# 图谱强制步骤注入 Agent 配置（ADV-127 收口）——DEPRECATED

> **DEPRECATED（2026-11-29 ADV-153）**：13 个 `.codex/agents/*.toml` 已删除，TOML 入口不复存在；执行步骤绑定唯一入口收敛为 `agents/runbooks/<unit>.md`。替代笔记：[adv153-single-session-no-subagent.md](adv153-single-session-no-subagent.md)。本笔记保留作历史背景，不再按其内容操作。

- 日期：2026-11-28
- 结论（历史）：GitNexus 图谱工具已注册但 5 个执行单元（architecture/backend/frontend/review/test）的 TOML 与 runbook 从未绑定使用步骤，导致 Agent 不读图谱；现已注入「开工 context/impact + 收尾 detect-changes」强制步骤并哈希轮换，verify_agents 1852 项全 PASS。

## 现状

- ADV-127 已把 gitnexus 注册进 agents/tools/registry.json（scripts/gitnexus.ps1 封装、≥120s 超时预算）并列入 7 个单元工具清单；.git/hooks/post-commit 每次 commit 后自动后台增量 analyze（实测 44.8s）。
- 但 5 个核心执行单元的 .codex/agents/*.toml 与 agents/runbooks/*.md 中无任何 gitnexus 字样，Agent 只按步骤 1「读调用链/测试」用纯文本搜索，图谱从未被实际调用。
- java_developer 在 agents/registry.json 的 tools 数组也漏挂 gitnexus（registry 有 6 处挂载但不含 backend）。

## 根因

- 工具注册 ≠ 使用绑定：registry 的 tools 列表只声明可用，执行步骤才是行为入口；两处不同步时 Agent 只信 TOML 指令。
- 改动已登记批准资产必须按 governance-hash-rotation-runbook 同步哈希，否则 verify_agents 直接 FAIL。

## 结论与复用条件

- 改动点：5 TOML + 5 runbook 注入图谱步骤与工具行；AGENTS.md 委派红线段注入图谱口径；.agent/rules/mandatory-delegation.md 执行要求加第 3 条；registry java_developer 补挂 gitnexus；12 资产哈希轮换（旧值进 previous_sha256）。
- 验证：py -3 .agent/tools/verify_agents.py → 1852 checks PASS；py -3 .agent/tools/sync_antigravity_agents.py 生成 13 个 Antigravity 子代理；detect-changes 对纯配置批次报「无符号重叠」属预期。
- 复用条件：后续新增执行单元或改执行步骤时，工具清单（registry）与执行步骤（TOML+runbook）必须同批注入，缺一处即不生效；改登记资产按 governance-hash-rotation-runbook 轮换。
