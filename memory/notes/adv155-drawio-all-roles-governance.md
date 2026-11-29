---
topic: drawio-skill 全员登记与三缺口收口
jira: ADV-155
date: 2026-11-29
status: PASS
---

# ADV-155：drawio-skill 全员图表技能治理 + ADV-154 三缺口修复

## 现状

ADV-154 审计报告三处低风险缺口后，Bean 裁决「drawio-skill 应该所有人都要，架构要画项目架构图，开发要画流程图」，授权主会话直接修复。

## 修复内容

1. **drawio-skill 全员登记**：13 个 role 的 skills 数组统一追加（registry JSON 对象操作），13 份 runbook 的 Skills 表行同步；批准资产新增第 10 个 Skill（`.agent/skills/drawio-skill/SKILL.md`），counts.skills 9→10、approved_assets 204→205。
2. **AGENTS.md 双处修补**：画图协议段改写为 drawio-skill 口径；安全编码基线红线末补「规则与命令清单见 .agent/rules/security-baseline.md，修改安全门禁前先读 docs/quality/DECISIONS.md」。
3. **diagram-standards 直链**：solution_architect / data_engineer（docs/diagrams 写域归属）两份 runbook 补规则文件链接。

## 哈希轮换（三轮收敛）

批准资产轮换共 16 条：AGENTS.md、agents/registry.json、agents/README.md + 13 份 runbook（旧值进 previous_sha256，仅保留上一级）。教训：**批量改 runbook 时必须按「文件改动全集」轮换，不能只轮换「语义上主要改的」**——verify_agents 的 approved content 检查按登记资产逐一比对，12 份 Skills 行被改的 runbook 第一次漏轮换即报 FAIL。Skills 表行追加时注意管道符位置（`、drawio-skill |`，不能落在 `|` 之后）与顿号前空格。

## 结论

verify_agents 1833 项全绿（含新链接的本地链接检查）；三处缺口全部收口，双端规则与 Skill 匹配达到零缺口。Bean 工作区的业务改动（api/common/sonar-project.properties）未触碰。

