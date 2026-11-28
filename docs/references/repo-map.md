# 仓库目录地图

```
ai-demo/
├─ src/main/java/ai/demo/v2/        后端源码（单模块）
├─ src/main/resources/              配置与资源
├─ src/test/java/                   单元测试（JUnit 5）
├─ frontend/                        Vue 前端工程（建立后生效）
├─ quality/                         Playwright / JMeter / Postman 资产
├─ ops/                             docker/ 与 prometheus/
├─ scripts/                         一键脚本（sonar、jmeter 等）
├─ docs/                            需求、架构、设计、安全、评审、指南、Agent 治理
│  └─ quality/                      DECISIONS.md、TOOLCHAIN.md
├─ .github/workflows/               CI（quality.yml）
├─ .artifacts/                      运行产物（gitignore）
├─ .codex/                          Agent 配置、hooks、项目级 Codex 配置
├─ .agent/                         仓库技能 + 自检脚本（文档在 Notion）
├─ agents/                          角色索引（章程正文在 Notion）
├─ skills/                          技能编写入口与模板
└─ docs/references/                      共享事实与模板
```

## 约定

- 运行产物（JMeter/Playwright 报告、日志、扫描输出）写入 `.artifacts/`，不入库、不散落根目录。
- 配置入口保留在根目录（`pom.xml`、`package.json`、`eslint.config.js`、`.stylelintrc.json`、`sonar-project.properties`），移动成本高于收益。
- `IdeaProjects4/ai-demo`（v1）是只读参考仓库，任何改动只落 v2。
- 人类文档统一在 Notion 项目页（`41ec164a-7ba0-81eb-b830-f120b2292ea5`）下的 8 个分区；仓库只保留运行时可加载内容（Agent TOML、Hook、Skill、AGENTS.md、references）。

## 文档归属速查

| 目录 | 归属 Agent |
| --- | --- |
| `docs/requirements/` | 产品经理 |
| `docs/architecture/` | 系统架构师 |
| `docs/design/` | UI/UX |
| `docs/security/` | 安全 |
| `docs/reviews/` | Code Review |
| `docs/guides/`、`docs/changelog/`、`docs/notes/` | 文档 |
| `docs/agents/` | 平台治理 |
