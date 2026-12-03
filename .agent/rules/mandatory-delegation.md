---
trigger: always_on
---

# 单会话执行与路由红线 (Single-Session Routing)

**禁 spawn**：2026-11-29 起（ADV-153，Bean 指令）双端一致禁止 spawn 子 Agent / `invoke_subagent`——多 Agent 并发导致 LLM 网关过载（504），Antigravity 自定义子 Agent 另按 4 倍配额计费。旧版「常态授权调用子 Agent」废止。13 个执行单元不实例化为独立会话。

## 写域强制路由（主会话 / main_orchestrator 严禁直接编辑以下目标）

| 目标写域 | 责任单元（主会话按其手册切换执行） |
| --- | --- |
| `api/**`、`common/**`、`gateway/**`、`pom.xml` | `java_developer` |
| `web/**`（.vue / .ts / .css） | `vue_developer` |
| `ops/mysql/**`、`ops/doris/**`、数据字典 / ER 图 | `data_engineer` |
| `docs/prd/**`、需求拆解 / AC | `product_manager` |
| `docs/architecture/**`、接口 / 库表契约 / ADR | `solution_architect` |
| `docs/design/**`、Figma / 交互原型 | `ui_ux_designer` |
| `ops/docker*`、`.github/workflows/**`、`scripts/**` | `devops_engineer` |
| `quality/**`、测试计划 / 自动化测试 | `ai_test_engineer` |
| 代码审查 / 安全审计 / 文档同步 / 独立验收 | `code_reviewer` / `security_engineer` / `tech_writer` / `acceptance` |

## 执行要求

1. 执行前按 SPEC-ROUTING-MATRIX 把交付文件归属唯一责任单元；跨 ≥2 个写域的任务先拆子任务清单、落任务包（`agents/tasks/<task>.json`），单线程按依赖顺序切换对应角色手册完成，同目录同一时刻仅一个角色在写。
2. 切换角色时按 `agents/runbooks/<unit>.md` 执行：读对应 `docs/standards/<domain>/STANDARD.md` 总则再动交付文件；工具、红线与 Jira/Notion 义务随手册生效。
3. 业务代码与调用链变更（`api/`、`common/`、`gateway/`、`web/`、`ops/` 下实现代码）的图谱红线：开工先经 `scripts/gitnexus.ps1` 的 `context` / `impact` 查调用链与影响面，并把结论写入交付记录（索引未同步先 `npm run graph:analyze`，正常由 `.git/hooks/post-commit` 自动刷新）；收尾提交前运行 `detect-changes -Scope all` 并记录风险结论（`partial`/`truncated` 最多重跑 1 次，仍异常则改用 `git diff` 核验），HIGH / CRITICAL / UNKNOWN 不得静默放行。**豁免**：纯文档（`docs/`、`memory/`）、治理资产（`AGENTS.md`、`.agent/`、`agents/`、`.codex/`）、配置模板、hook 脚本、schema 及 `.gitignore` 修改不触发 `impact` 与 `detect-changes`。
4. 作者自测之外，交付前必须由未参与该产物的复核角色（`acceptance` 或 `code_reviewer` 手册口径）做独立复核；同一会话先后切换的作者与复核者必须对应不同交付产物，不得对同一产物既写又验。
5. 治理与文档小修（`AGENTS.md`、`.agent/**`、治理类 docs）可由主会话直接处理。

## 唯一豁免

- 纯只读提问 / 代码解释；
- Bean 本人明确指令豁免（须记录原话）。
