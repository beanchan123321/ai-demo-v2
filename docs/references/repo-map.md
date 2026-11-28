# 仓库目录地图

```
ai-demo/
├─ common/                          公共模块（工具类、统一响应与基础设施）
├─ api/                             微服务模块集（多模块 Maven）
│  ├─ admin-api/                    管理端业务服务
│  ├─ admin-auth/                   认证授权服务
│  ├─ admin-log/                    日志服务
│  ├─ data-warehouse/               数据仓库服务
│  ├─ data-bi/                      BI 分析服务
│  ├─ monitor-service/              监控服务
│  └─ kb-service/                   知识库服务（端口 8092）
├─ gateway/admin-gateway/           统一网关（鉴权与路由）
├─ web/                             微前端工作区（pnpm）
│  ├─ apps/                         前端应用
│  └─ packages/shared/              共享组件与工具包
├─ quality/                         Playwright / JMeter / Postman 资产
├─ ops/                             docker/ 与 prometheus/
├─ scripts/                         一键脚本（sonar、jmeter 等）
├─ docs/                            需求、架构、设计、安全、评审、指南、Agent 治理
│  ├─ standards/                    18 领域总则 + 细则（APPROVED）
│  ├─ prd/                          需求 PRD（Jira ADV 关联）
│  ├─ quality/                      DECISIONS.md、TOOLCHAIN.md
│  └─ references/                   共享事实与模板
├─ .github/workflows/               CI（quality.yml）
├─ .artifacts/                      运行产物（gitignore）
├─ .codex/                          13 个 Agent TOML 与项目级 Codex 配置
├─ .agent/                          rules/ 规范入口、agents/ 子代理、skills/、tools/、workflows/
├─ .agents/                         Codex Skills 镜像（sync_codex_skills.py 同步）
└─ agents/                          角色索引、registry.json 与任务契约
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
