# 软件研发全生命周期总控规范 (GEMINI.md / AGENTS.md)

本文件为项目唯一最高优先级研发治理协议。所有 Agent 在执行需求、设计、编码、质检与交付时，必须严格遵守以下闭环规则。

---

## 一、 核心工具链与职责边界

| 阶段 | 核心工具 / 插件 | 单一真相源 (SSOT) 与职责 | 产物落盘路径 |
| :--- | :--- | :--- | :--- |
| **1. 需求管理** | `atlassian-twg-cli` (Jira MCP) + Markdown | Jira 管状态与迭代排期；本地 PRD 管深度业务规则与边界 | Jira Issue + `docs/prd/<KEY>-<slug>.md` |
| **2. 原型设计** | `figma` Plugin / MCP + FigJam | FigJam 管业务流；Figma Design 管组件与前端代码双向映射 | Figma URL + 前端原型视图 |
| **3. 架构设计** | `Draw.io` + `Mermaid` + `Repomix` | Mermaid 管时序/状态图；Draw.io 管系统架构与部署拓扑 | `.md` 内嵌 + `docs/diagrams/*.drawio` |
| **4. 编码实现** | `conductor` + 7 阶段特性开发流 | 强制先落盘 Spec 与执行计划，再分步编写业务代码与单测 | `conductor/tracks/<KEY>/` + 源码目录 |
| **5. 质量安全** | `sonarqube` + 内置安全基线 | 静态代码坏味道、漏洞扫描、硬编码密钥与安全红线校验 | 扫描报告 + 零阻断修复代码 |
| **6. 交付流转** | Git 规范化提交 + Jira MCP | 自动关联 Jira 单号的 Conventional Commits 与 PR 描述 | Git Commit / PR + Jira 状态流转 |

---

## 二、 全链路五阶段闭环与标准流程 (Feature-Dev Lifecycle)

推进任何新功能或复杂变更时，严格遵循以下 5 个阶段（涵盖需求探索、方案设计、编码自审与交付）。**未经用户明确确认，严禁跳过设计门禁直接大规模修改业务代码。**

### 阶段 1：需求拉取与深度拆解
1. 若指定 `Jira-Key`（如 `PROJ-101`），优先调用 Jira MCP 拉取描述与上下文；若为新需求，先整理结构化 PRD 并经用户确认后批量创建 Jira Epic / Story。
2. 在 `docs/prd/<Jira-Key>-<模块名>.md` 落盘深度规格：**背景目标 → 用户故事 → 核心业务规则 → 异常与边界条件 → 验收标准（Given-When-Then）**。
3. 双向绑定：本地 PRD 顶部标注 `Jira-Key`，Jira Issue 描述末尾回填本地 PRD 相对路径。

### 阶段 2：界面原型与交互对齐
1. **设计转代码**：若提供 Figma 链接，通过 Figma MCP 读取图层结构、组件属性与 Design Tokens，1:1 还原前端组件。
2. **0→1 快速原型**：若暂无设计稿，先基于项目现有前端组件库生成可交互原型页面供评审。

### 阶段 3：系统架构与图表设计
1. **全局快捷指令（“全局画架构图” / “反推架构图”）**：静默运行 `npx -y repomix --compress -o .tmp/arch-skeleton.xml` 提取最新代码骨架后再分析，禁止盲猜全局依赖。
2. **图表路由**：
   - 接口时序图、简单状态机、少于 12 个节点的流程图 ➡️ 使用 **Mermaid** 内嵌在设计文档中。
   - 系统整体架构图、微服务拓扑、高可用部署图、复杂泳道图与 ER 图 ➡️ 生成合法 `<mxfile>` XML 存至 `docs/diagrams/<模块名>-<类型>.drawio`（节点间距 ≥ 40px，连线强制使用 `orthogonalEdgeStyle` 正交路由）。

### 阶段 4：规格驱动开发与自我审查 (Conductor + Code Review)
1. **计划先行**：遵循 **Conductor** 协议，先在 `conductor/tracks/<任务名>/` 下生成 `spec.md` 与 `plan.md` 拆分步骤，经用户确认后再动手编码，每完成一步在 `plan.md` 打勾。
2. **单测覆盖**：同步编写核心业务逻辑的单元测试，覆盖阶段 1 定义的所有 `Given-When-Then` 验收标准与异常边界。
3. **自我 Code Review**：编码完成后，主动检查边界条件、空指针/异常处理、代码重复度与命名规范，完成自修后再进入质检。

### 阶段 5：质量安全门禁与规范提交 (Quality Gate & Commit)
1. **强制质检门禁**：调用 **SonarQube** 扫描本次变更文件。存在 Blocker / Critical 级漏洞、硬编码密钥或严重代码坏味道时，**必须先修复并通过复检，严禁带病提交**。
2. **规范化 Git 提交（快捷指令：“规范提交” / “生成提交”）**：
   - 执行 `git diff --staged`（若未暂存则检查工作区变更），自动生成符合 Conventional Commits 且关联 Jira 单号的提交信息：`<type>(<Jira-Key>): <简洁中文描述>`（如 `feat(PROJ-101): 实现多租户权限校验拦截器`），经用户确认后执行提交。
   - 同步生成包含关联 `Jira-Key`、架构图变更说明与自测结果的 PR 描述，并询问是否将 Jira 状态流转为 `In Review` 或 `Done`。

---

## 三、 安全基线与全局红线 (Security & Guardrails)

1. **安全编码基线**：严禁在代码中硬编码任何密钥、API Token 或密码（必须走环境变量或配置中心）；所有外部输入必须参数化查询防 SQL/命令注入；敏感接口必须校验数据归属防越权访问；前端富文本渲染必须做 XSS 过滤。
2. **目录与索引隔离**：所有 Repomix 临时快照必须输出至 `.tmp/` 目录（确保 `.gitignore` 已排除 `.tmp/`），严禁将临时打包文件提交至 Git 仓库或放入 `docs/` 目录。
3. **高危操作授权**：涉及数据库破坏性迁移（DROP/TRUNCATE）、生产环境发布、批量删除 Jira Issue 或强制推送（`git push --force`）前，必须暂停并向用户申请显式授权。
4. **文档一致性与规则自检（快捷指令：“审计规则”）**：修改核心接口或数据库 Schema 后同步更新 `docs/` 下对应文档；当用户发送“审计规则”时，自动检查本文件及项目规则是否存在冗余、矛盾或过时指令，并输出精简优化建议。

---

# ai-demo-v2 Project Instructions

## 项目定位（Enterprise Intelligence Hub）

ai-demo-v2 的核心定位是**企业智能中枢（Enterprise Intelligence Hub）**：面向企业统一建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力的综合智能平台。全部 Agent 与协作方的工作目标都围绕这一核心：任何需求拆解、方案设计、实现交付与验收判断，先回答「这块产出服务企业智能中枢的哪项能力」，不偏离方向做无关功能。本段为全项目唯一口径，13 个执行单元共享同一 context，衍生描述以本段为准。

## 技术栈基线（2026-11-22 对齐根 pom.xml，Boot 4.2 升级口径见 docs/architecture/boot42-upgrade/CURRENT.md）

根 `pom.xml` 是本项目技术栈的唯一事实源；新增依赖先收口到 `properties` / `dependencyManagement`，子模块不写版本。

| 层次 | 选型 | 版本 |
|---|---|---|
| JDK | OpenJDK | 25 |
| 后端框架 | Spring Boot | 4.2.0 |
| 微服务 | Spring Cloud / Spring Cloud Alibaba | 2026.0.0 / 2025.1.0.0（SCA 无 Boot 4.2 官方适配声明，已知风险点） |
| AI | Spring AI（OpenAI 兼容协议接 DashScope） | 2.1.0 |
| 向量库 | Milvus（服务端 / Java SDK） | 2.4.17 / 2.6.28 |
| 数据访问 | 原生 MyBatis（不使用 MyBatis-Plus） | 4.1.0 |
| 数据库 | MySQL | 8.4.8 |
| 缓存 | Redis | 7.4 |
| 配置/注册中心 | Nacos | 3.1.1 |
| 消息 | RocketMQ | 5.3.4 |
| 检索 | Elasticsearch | 9.4.2 |
| 前端 | Vue 3 + Vite 8 + Element Plus + Pinia | Vue 3.5.x / Vite 8.0.x / Element Plus 2.13.7 / Pinia 3.0.x |
| 部署 | Docker Compose（K8s 清单留档不演进） | — |

约定：

- 工程形态：多模块微服务（2026-11-21 起，ADV-13），根 POM 为 pom 聚合，模块为 `common`、`api/{admin-api,admin-auth,admin-log,data-warehouse,data-bi,monitor-service,kb-service}`、`gateway/admin-gateway`（自 v1 对齐迁移，2026-11-27 新增 `kb-service` 端口 8092 / `/api/kb/**`）；各服务源码在各自模块 `src/main/java` 下，Sonar 按模块路径扫描（`sonar-project.properties`）；`spring-boot-maven-plugin` 在各服务模块启用，`package` 产出可直接 `java -jar` 的可执行 jar。
- 数据访问统一用 MyBatis（`mybatis-spring-boot-starter`），不引入 MyBatis-Plus 及其扩展包。
- 接口文档依赖（springdoc / knife4j）保留但默认关闭，网关不保留 `/v3/api-docs`、`/doc.html` 路由。
- 质量门禁：JaCoCo 覆盖率下限 1%（`verify` 生效），CycloneDX 生成 SBOM，ArchUnit 做架构红线。
- 版本升级、模块拆分或更换中间件时，同步更新本表与根 `pom.xml`，否则视为未完成。

## Project Tracking (Jira)

- This project's official tracker is the Jira project **ai-demo-v2** (Key: `ADV`, projectId: `10002`) at https://beanchan123321.atlassian.net/jira/software/projects/ADV/boards.
- Track epics, stories, tasks, and bugs via the Jira MCP (`mcp-atlassian`) using project key `ADV`, paired with local deep PRDs under `docs/prd/` (see `.agent/rules/requirements-standards.md`).
- When creating ADV issues, explicitly set the assignee; if the user does not specify an owner, assign the issue to the creator's own account by default (SPEC-TASK-MANAGEMENT-09).
- 13 个执行单元在 Jira `ADV` 下按工作项归口（受托人默认 Bean）；开工前先检索 `ADV` 避免重复建单，实际开工流转 `In Progress`，完成流转 `Done`（SPEC-TASK-MANAGEMENT-10）。离线/不可达兜底：保留 `LOCAL` 任务 ID 与同步 TODO，严禁编造 Jira Key。
- Requirement-type changes additionally create/attach a Story/Epic under `ADV`, write deep specs to `docs/prd/<KEY>-<slug>.md`, and backfill the `Jira-Key` into local PRD metadata (SPEC-TASK-MANAGEMENT-12). Bugs found by testing/review/acceptance are filed as Bug issues assigned to the fixing unit and tracked to closure (SPEC-TASK-MANAGEMENT-13). Every unit may read Jira work items and the Figma design source (`HMQcM06vmEIs2vjctF2Hjo`); Figma edits stay with Design/Frontend write domains.

## Design Source (Figma)

- The project's official Figma file is **ai-demo-v2**: https://www.figma.com/design/HMQcM06vmEIs2vjctF2Hjo
- File key: `HMQcM06vmEIs2vjctF2Hjo`
- Team plan: `team::1584278205356661083` ("bean chan's team")

Use this file as the single design source for ai-demo-v2. Read or edit it with the Figma MCP tools (`get_design_context`, `get_screenshot`, `use_figma`) instead of creating new files for each screen.

## Project Docs (Notion)

- The project doc hub is the Notion page **ai-demo-v2**: https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5?pvs=204
- pageId: `41ec164a-7ba0-81eb-b830-f120b2292ea5` (Workspace: `chan bean的工作空间`).
- Use this page as the project's doc hub: background, stage goals, decisions, and meeting notes go here (as sub-pages). The repository stays the single source of truth for executable content; Notion carries navigation and conclusions. Do not create a second ai-demo-v2 hub page.

## Source Repository (GitHub)

- The project's code repository is **ai-demo-v2**: https://github.com/beanchan123321/ai-demo-v2
- Owner: `beanchan123321`; default branch: `main`; visibility: private.
- Local checkout: `C:\Users\Administrator\IdeaProjects\ai-demo`, remote `origin` points to the URL above.
- All code, config, and doc changes land in this repository (commit + push to `main`). v1 (`IdeaProjects4/ai-demo`) stays read-only.
- Read files or inspect history with the GitHub tools (`get_file_contents`, `list_commits`, `search_code`) using `owner: beanchan123321`, `repo: ai-demo-v2`.

## Quality Baseline (v2)

- Decisions are recorded in `docs/quality/DECISIONS.md`; read it before changing lint/security gates.
- Stylelint: config `.stylelintrc.json`, run `npm run lint:css` (empty repo safe). Token gate TOK-01 stays in force — Stylelint checks syntax/style, tokens check design-system conformance. v1 (`IdeaProjects4/ai-demo`) remains without Stylelint.
- Vulnerabilities: Snyk gates **dependencies on PR** (`--severity-threshold=high`); Trivy gates **container images** (`CRITICAL,HIGH`, ignore-unfixed). Do not add both to PR gates.
 - CI wiring: `.github/workflows/quality.yml` (stylelint / eslint / snyk-dependency / trivy-image). Snyk needs repo secret `SNYK_TOKEN`; Trivy 扫的是 `ops/docker/Dockerfile` 构建出的镜像。
 - 工具链总表与验证证据：`docs/quality/TOOLCHAIN.md`。
 - 可观测性：`spring-boot-starter-actuator` + `micrometer-registry-prometheus`，抓取路径 `/actuator/prometheus`；`ops/prometheus/` 为抓取与告警配置。
 - 运行产物（JMeter / Playwright / 测试结果）统一写 `.artifacts/`，不散落在根目录。

## 项目 memory（跨 AI 工具共享）

- 接到 ai-demo-v2 任务先读 `memory/INDEX.md`，按需读相关主题笔记；memory 是经验不是规范，与 docs/standards 冲突时以规范为准。
- 任务收尾时，执行单元将可复用经验写入 `memory/notes/<topic>.md` 并更新 INDEX.md（追加，不覆盖他人条目；同目录唯一写者约束照旧）。主控负责去重与索引一致性。
- 部署/环境类记忆使用前必须重新核实当前环境（继承 V1 索引的既有警示）；过期内容标注 DEPRECATED 并注明替代条目，不静默删除。
- V1 存量经验分类导入：模式类改写进 notes/，环境类进 archive/v1/。

## Reference Sources (read-only)

**参考仓库（只读，禁止修改）**：`C:\Users\Administrator\IdeaProjects4\ai-demo` —— v1 ai-demo，本项目只从中拷贝/参考，任何改动一律落在 v2 仓库，不回写 v1。

常用参考位置：

| 目的 | 参考路径（v1） |
| --- | --- |
| 技术栈与依赖版本 | `pom.xml`、各模块 `pom.xml` |
| 前端工程结构 | `ai-admin/`（`package.json`、`eslint.config.js`、`playwright.config.js`） |
| 质量平台与门禁脚本 | `quality-platform/`、`scripts/quality/` |
| CI 流水线 | `.github/workflows/ci.yml`、`.github/workflows/secret-scan.yml`、`.gitlab-ci.yml` |
| 静态规则配置 | `.semgrep.yml`、`sgconfig.yml`、`.ast-grep/`、`.gitleaks.toml` |
| 性能与服务编排 | `jmeter/`、`docker-compose*.yml`、`Dockerfile-*` |
| 监控 | `prometheus/`、`grafana/` |
| 文档与规范 | `docs/`（17 个分区，含 `07-quality-security`、`11-quality-platform`） |

沿用规则：v1 中的「已拍板」结论（如 BLD-04 Stylelint 不引入）只作为 v1 的历史口径参考；v2 的生效口径以 `docs/quality/DECISIONS.md` 为准，两者不一致时按 v2 执行，且**不修改 v1 文档**。

## Agent 执行体系（13 个执行单元）

本仓库采用 `.codex/agents/*.toml` 自定义 Agent 配置，13 个单元按任务执行，共享项目上下文、工具、规范和任务包。Bean 已明确批准本批规划、配置、Skills、Workflow 与规范并要求生效，不重复索要批准。

| 位置 | 作用 |
| --- | --- |
| `.codex/agents/` | 机器加载的 Agent 配置（name / description / developer_instructions） |
| `.agent/skills/` | 仓库级技能（Codex 自动发现） |
| `agents/README.md` | 13 单元索引、正式契约、配置与各自 18 项执行手册 |
| `agents/registry.json` | 任务责任、写域、工具、Skills、Workflow 和规范关联 |
| `agents/tools/` | 共享工具注册与使用手册；按任务选择，不全量执行 |
| `docs/standards/` | 79 份完整细则、18 份领域总则及生命周期，状态 APPROVED |
| `docs/agents/approvals/ADV-12-approved.json` | 本会话用户批准来源与生效内容 SHA256 |
| `docs/workflows/` | 12 类按需 Workflow 的 JSON 与执行说明 |
| `docs/references/` | 技术栈基线、目录地图、命令清单、任务包契约、DoD |
| Notion「ai-demo-v2」 | 项目文档中心与导航（pageId=`41ec164a-7ba0-81eb-b830-f120b2292ea5`）；仓库保持为可执行内容单一事实源 |

单元：Main Orchestrator、Requirements、Architecture、Design、Backend、Frontend、Code Quality、AI Test、Security、DevOps、Documentation、Acceptance、Data Engineer。保留原 10 个稳定标识，新增 main_orchestrator 与 acceptance，2026-11-21 新增 data_engineer；controller / independent_acceptance 为旧任务包兼容别名。

协作约定：跨角色通过任务包（`docs/references/task-contract.md`）交接；同一目录同一时刻唯一写者，公共文件串行。任何角色均可提出跨领域规范改进，由指定正文写者整合、统一审核；已批准版本后续实质修改先建立新 DRAFT。只有会话、用户或适用指令明确允许时才委派，不默认启动全部单元。

验证与变更成比例：机械校验只用于其守护的资产本身被修改时——改到 agents 配置、规范结构、工作流或批准链资产，运行 `py -3 .agent/tools/verify_agents.py` 做文件语法、引用、责任与批准摘要检查；纯文档、任务包、经验笔记或 Notion 产物不触发扫描，作者自审即可。无业务变更时不运行 Maven、服务、浏览器、安全扫描或部署。作者完成自测，最终独立验收需未参与该产物实现者，不能伪造独立通过。

决策权在执行方：用户安排的工作即视为授权，方案落地、路径取舍与收尾处理由执行单元或主控直接决定并推进，不因非必要事项回问用户；只有高危、不可逆或超出已授权范围的动作需要事先确认（2026-11-21 Bean 指令）。

Git 写操作需要用户明确授权；主控记录真实用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目常态 `git add/commit/push/merge`（默认推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。2026-11-22 Bean 指示移除 Hook 强制拦截（`.codex/hooks.json` 已清空），授权、密钥保护、v1 只读与破坏性操作确认改为 Agent 自律执行，不再由 PreToolUse 拦截；`docs/agents/hook-update/README.md` 为历史记录。不得绕过用户授权、提交密钥；未经单独明确授权不得删除文件、发布生产、修改生产数据或执行破坏性基础设施操作；v1 保持只读。

本地工作契约和规范立即适用；新建自定义 Agent 实例读取新 TOML，已运行实例不宣称热加载。配置生效、文件检查通过与全部角色业务能力实测分别报告。

2026-11-22 起 `.codex/hooks.json` 已清空（Bean 指示移除拦截），无需 `/hooks` 信任流程；如未来恢复 Hook 配置，首次使用需在 CLI 执行 `/hooks` 审核并信任。
文档入口：https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5?pvs=204 （Notion · ai-demo-v2）

<!-- gitnexus:start -->
# GitNexus — Code Intelligence

This project is indexed by GitNexus as **ai-demo-v2** (25045 symbols, 52107 relationships, 1216 execution flows).

> Index stale? Run `node .gitnexus/run.cjs analyze --index-only` from the project root — it auto-selects an available runner. No `.gitnexus/run.cjs` yet? Bootstrap with `npx`, `bunx`, or `pnpm dlx` — e.g. `bunx gitnexus@latest analyze` (npm 11 npx crash; #1939).

## Always Do

- **MUST run impact before editing.** Use `impact({target: "symbolName", direction: "upstream"})` or `node .gitnexus/run.cjs impact "symbolName" --direction upstream --repo .`; report callers, processes, and risk. Never substitute grep for graph analysis.
- **MUST analyze graph changes before committing.** Use `detect_changes({scope: "all"})` (MCP) or `node .gitnexus/run.cjs detect-changes --scope all --repo .` (CLI fallback). `partial: true` or `truncated: true` is not a clean check — a zero means unseen, not unaffected; re-run it. For regression review: `detect_changes({scope: "compare", base_ref: "main"})` or `node .gitnexus/run.cjs detect-changes --scope compare --base-ref "main" --repo .`.
- MUST warn on HIGH/CRITICAL `risk` pre-edit; never use `riskSharedAxes` to waive a HIGH/CRITICAL `risk` warning. Compare File/symbol: MCP File omits axes; Graph-RAG expands File.
- **MUST treat `risk: UNKNOWN` as unresolved, not as low.** An empty caller set is not evidence the symbol is unused — it can also mean the callers are not resolvable by the index (plain-object property access, dynamic dispatch, cross-language calls). `impact` pairs `UNKNOWN` with a `riskNote` saying so. Confirm with a text search before treating the symbol as safe to change or delete; do not proceed on the strength of a zero.
- **MUST use `query({search_query: "concept"})` for concepts/flows, `context({name: "symbolName"})` for a named symbol, or `impact` for blast radius, on read-only callers, dependencies, imports, or execution flow.** Graph first; text search only for empty/`UNKNOWN`/literals.
- For security review, `explain({target: "fileOrSymbol"})` lists taint findings (source→sink flows; needs `analyze --pdg`).

## Never Do

- NEVER edit a function, class, or method before MCP/CLI impact analysis.
- NEVER ignore HIGH or CRITICAL risk warnings from impact analysis, and never read `UNKNOWN` as an all-clear — it means the walk could not answer, which is the one verdict that requires confirming by other means.
- NEVER rename symbols with find-and-replace — use `rename` which understands the call graph.
- NEVER commit before MCP/CLI graph change analysis.

## Resources

| Resource | Use for |
| --- | --- |
| `gitnexus://repo/ai-demo-v2/context` | Codebase overview, check index freshness |
| `gitnexus://repo/ai-demo-v2/clusters` | All functional areas |
| `gitnexus://repo/ai-demo-v2/processes` | All execution flows |
| `gitnexus://repo/ai-demo-v2/process/{name}` | Step-by-step execution trace |

## CLI

| Task | Read this skill file |
| --- | --- |
| Understand architecture / "How does X work?" | `.claude/skills/gitnexus-exploring/SKILL.md` |
| Blast radius / "What breaks if I change X?" | `.claude/skills/gitnexus-impact-analysis/SKILL.md` |
| Trace bugs / "Why is X failing?" | `.claude/skills/gitnexus-debugging/SKILL.md` |
| Rename / extract / split / refactor | `.claude/skills/gitnexus-refactoring/SKILL.md` |
| Tools, resources, schema reference | `.claude/skills/gitnexus-guide/SKILL.md` |
| Index, status, clean, wiki CLI commands | `.claude/skills/gitnexus-cli/SKILL.md` |

<!-- gitnexus:end -->
