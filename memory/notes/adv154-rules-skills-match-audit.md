---
topic: 双端记忆入口规则与技能匹配审计
jira: ADV-154
date: 2026-11-29
status: PASS
---

# ADV-154：AGENTS.md / GEMINI.md 规则与 Skill 精准匹配审计

## 现状

按 Bean 指令逐项核对双端记忆入口对 `.agent/rules/*`（20 份）与 `.agent/skills/*`（11 个）的覆盖完整性。仓库根无 `GEMINI.md`（2026-11-28 瘦身批次删除），Antigravity 会话启动靠全局软链 `C:\Users\Administrator\.gemini\GEMINI.md` → `C:\Users\Administrator\.agents\AGENTS.md`（仅用户偏好 + secrets 协议，不含仓库协议），仓库协议覆盖由 `.agent/rules` 自动触发补齐。

## 匹配矩阵

### 规则层（20 份，无失配）

| 触发类型 | 规则 | AGENTS.md 点名 | 承接链 |
| --- | --- | --- | --- |
| always_on | mandatory-delegation.md | 是 | 首屏「单会话执行协议」段落 + 首屏末「完整红线见 .agent/rules/mandatory-delegation.md」 |
| always_on | security-baseline.md | 否 | feature-dev workflow 第 4 阶段直链 + always_on 自动触发 |
| glob × 5 | backend / frontend / testing / devops / db-schema-sync | 仅 db-schema-sync | Antigravity glob 自动注入；Codex 端靠各角色 runbook 的 `docs/standards/<domain>/STANDARD.md` 直链承接 |
| model_decision × 13 | acceptance / architecture-api-db / architecture-tech-doc-sync / data-warehouse / diagram / documentation / notion-doc-sync / orchestration / product / requirements-product-sync / requirements / security / ui-ux | 仅 3 份（architecture-tech-doc-sync / notion-doc-sync / requirements-product-sync） | Antigravity 语义触发；Codex 端靠 runbook `docs/standards/` 直链承接 |

- 20 份规则全部有触发头（2 always_on / 5 glob / 13 model_decision），Antigravity 侧 100% 可自动触发；5 份 glob 头无 description 但其触发方式不依赖 description，无害。
- 20 份规则全部通过正文链接到 `docs/standards/` SSOT（4 份路由型规则除外），无失配链。

### 技能层（11 个，全部可达）

| 技能 | registry 登记 | 其他入口 | 备注 |
| --- | --- | --- | --- |
| agent-task-packet / project-context-check / standards-change-proposal | 全 13 单元 | — | 三件套全员 |
| quality-gate-run | 6 单元（后端/评审/测试/运维/主控/验收） | — | — |
| security-scan-triage / java-spring-change / vue-feature-change / independent-acceptance / documentation-sync | 各归口单元 | — | — |
| drawio-skill | 无 registry 登记 | AGENTS.md 画图协议段 + diagram-standards 规则正文 | 存在但无 role 行，低风险缺口 |
| `_template` | 无 | 同步脚本显式排除（`startswith("_")`） | 设计内排除，不算缺口 |

## 双端机制差异

| 端 | 记忆入口 | 规则匹配机制 | Skill 发现机制 |
| --- | --- | --- | --- |
| Codex | 仓库 AGENTS.md + 会话注入 skills 清单 | 无自动触发，靠 AGENTS.md 正文 + `agents/runbooks/<unit>.md` 直链 `docs/standards/` | 同步脚本镜像 `.agent/skills` → `.agents/skills`（10 目录，逐文件 md5 一致；`__pycache__` 3 个缓存文件差异无害） |
| Antigravity | 全局 GEMINI.md 软链（偏好）+ `.agent/rules` | 2 always_on + 5 glob + 13 model_decision 全自动触发 | `.agent/skills` 原生扫描 |

## 结论与缺口

**总判定：无「选择性遗忘」。20 规则 + 11 技能双端全部可达，规则头 100% 完整，镜像 md5 全量一致。**

三处低风险缺口（报告不动手，待 Bean 决策）：

1. AGENTS.md 未列 security-baseline.md —— always_on 自动触发覆盖 Antigravity，但 Codex 端无 AGENTS.md 正文引用；建议后续小修在 AGENTS.md 加一行指向 `.agent/rules/security-baseline.md`。
2. drawio-skill 无 registry 行 —— 存在但无 role 登记，靠 AGENTS.md 画图协议段可达；建议后续小修在 `agents/registry.json` 相应 role（solution_architect 或 ui_ux_designer）skills 数组加 `"drawio-skill"`。
3. diagram-standards 规则在 15 份 runbook 零直链 —— Codex 端需主会话切换 solution_architect / ui_ux_designer 手册时自觉查 `.agent/rules/diagram-standards.md`；AGENTS.md 画图协议段有等效约束（节点间距 ≥ 40px、正交路由、合法 mxfile），内容无遗漏但入口薄。

三项均不影响当前会话合规执行；Bean 批准后可一次小修收口（AGENTS.md 一行 + registry.json 一行，改后重跑 verify_agents 全绿 + 按 governance-hash-rotation-runbook 轮换哈希）。

