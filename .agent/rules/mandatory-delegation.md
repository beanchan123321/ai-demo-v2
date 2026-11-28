---
trigger: always_on
---

# 强制委派与路由红线 (Mandatory Delegation)

**常态委派授权**：用户下达研发任务即默认授权自动调用对应子 Agent（Antigravity `invoke_subagent` / Codex subagents），无需二次请示是否允许委派。

## 写域强制路由（主会话 / main_orchestrator 严禁直接编辑以下目标）

| 目标写域 | 必须派发 |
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

1. 派发时必须向子 Agent 传递目标文件路径、AC 与对应 `docs/standards/<domain>/STANDARD.md` 路径。
2. 跨 ≥2 个领域任务先拆解子任务清单，独立目录可并行派发；交付摘要必须显式列出「调用了哪些子 Agent + 各自验证证据」。
3. 架构 / 编码 / 评审 / 测试类单元的图谱红线：开工先经 `scripts/gitnexus.ps1` 的 `context` / `impact` 查调用链与影响面，并把结论写入交付记录（索引未同步先 `npm run graph:analyze`，正常由 `.git/hooks/post-commit` 自动刷新）；收尾提交前必须运行 `detect-changes -Scope all` 并记录风险结论，HIGH / CRITICAL / UNKNOWN 不得静默放行。
4. 任务交付前必须由未参与实现的 `acceptance` 或 `code_reviewer` 做独立复核。
5. 治理与文档小修（`AGENTS.md`、`.agent/**`、治理类 docs）可由主控直接处理。

## 唯一豁免

- 纯只读提问 / 代码解释；
- 用户明确指令「不要派子 Agent，直接改」。
