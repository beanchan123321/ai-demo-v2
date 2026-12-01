# 软件研发全生命周期总控规范 (AGENTS.md)

本文件为项目唯一最高优先级研发治理协议（Codex 与 Antigravity 共读同一文件），所有 Agent 严格遵守。

---

## 强制委派与路由协议（双端第一屏，不可绕过）

单会话执行协议（2026-11-29 Bean 指令，双端一致，不可绕过）：禁止 spawn 子 Agent / `invoke_subagent`——多 Agent 并发会导致 LLM 网关过载（504），Antigravity 自定义子 Agent 另按 4 倍配额计费；旧版「常态授权调用子 Agent」废止。13 个执行单元不再实例化为独立会话：主会话按 SPEC-ROUTING-MATRIX 逐文件归属写域责任单元，按对应 `agents/runbooks/<unit>.md` 角色手册切换执行，写域红线、工具约束与 Jira/Notion 义务随手册生效。主会话严禁直接编辑业务写域：`api/**`、`common/**`、`gateway/**`、`pom.xml` 属 `java_developer`；`web/**`（.vue/.ts/.css）属 `vue_developer`；`ops/mysql/**`、`ops/doris/**`、数据字典/ER 图属 `data_engineer`；`docs/prd/**` 属 `product_manager`；`docs/architecture/**` 属 `solution_architect`；`docs/design/**` 属 `ui_ux_designer`；`ops/docker*`、`.github/workflows/**`、`scripts/**` 属 `devops_engineer`；`quality/**` 与测试计划属 `ai_test_engineer`；审查/安全/文档/独立验收依次按 `code_reviewer`、`security_engineer`、`tech_writer`、`acceptance` 手册执行。跨 ≥2 写域任务先拆子任务清单并落任务包（`agents/tasks/<task>.json`），单线程按依赖顺序切换角色完成，同目录同一时刻仅一个角色在写；交付摘要列明各交付文件的归属单元与验证证据，作者自测外由未参与该产物的复核角色按手册复核。所有架构/编码/评审/测试类变更把 GitNexus 图谱作为强制步骤：开工先经 `scripts/gitnexus.ps1` 的 context/impact 查调用链与影响面（索引未同步先 `npm run graph:analyze`，正常由 post-commit hook 自动刷新），收尾提交前运行 `detect-changes -Scope all` 并记录风险结论，HIGH/CRITICAL/UNKNOWN 风险不得静默放行。治理与文档小修（`AGENTS.md`、`.agent/**`、治理类 docs）可由主会话直接处理。完整红线见 `.agent/rules/mandatory-delegation.md`。

## 一、 核心工具链与全链路闭环（SSOT + 五阶段）

| 阶段 | 核心工具 / 插件 | 单一真相源 (SSOT) 与职责 |
| :--- | :--- | :--- |
| **1. 需求管理** | `atlassian-twg-cli` (Jira MCP) + Markdown | Jira 管状态与迭代排期；本地 PRD 管深度业务规则与边界 |
| **2. 原型设计** | `figma` Plugin / MCP + FigJam | FigJam 管业务流；Figma Design 管组件与前端代码双向映射 |
| **3. 架构设计** | `Draw.io` + `Mermaid` + `Repomix` | Mermaid 管时序/状态图；Draw.io 管系统架构与部署拓扑 |
| **4. 编码实现** | 任务包契约（`docs/references/task-contract.md`）+ 7 阶段特性开发流 | 任务包定义写域与交接；规格与计划先行，再分步编码与单测 |
| **5. 质量安全** | `sonarqube` + 内置安全基线 | 静态坏味道、漏洞、硬编码密钥红线校验，零阻断才提交 |
| **6. 交付流转** | Git + Jira MCP | Conventional Commits 关联 Jira 单号；产物按五阶段落盘 |

推进新功能或复杂变更严格执行五阶段闭环，**未经确认严禁跳过设计门禁大规模改业务代码**：

1. **需求拆解**：有 Jira-Key 先用 Jira MCP 拉上下文；新需求先落 `docs/prd/<KEY>-<模块名>.md`（背景目标→用户故事→业务规则→异常边界→Given-When-Then 验收标准），经确认后建 Epic/Story；PRD 顶部标 Jira-Key，Issue 描述回填 PRD 路径。
2. **原型对齐**：有 Figma 链接走 Figma MCP 读图层/Tokens 1:1 还原；无稿先基于现有组件库出可交互原型评审。
系统架构/拓扑/部署/泳道/ER 图用 drawio-skill 生成合法 `<mxfile>` 存 `docs/diagrams/`（节点间距 ≥ 40px，正交路由）。
4. **规格开发自审**：接包先确认任务包（`agents/tasks/<task>.json`）写域与 AC，规格/计划先行再编码；单测覆盖全部 AC 与异常边界；完成后自审边界条件、空指针、重复度、命名再进质检。
5. **门禁与提交**：SonarQube 扫描本次变更，Blocker/Critical 与硬编码密钥必须修复复检；提交信息 `<type>(<Jira-Key>): <简洁中文描述>`，PR 描述含 Jira-Key、架构图变更与自测结果，并流转 Jira 状态。

唯一主链路为 **Jira（ADV）+ 本地 PRD（`docs/prd/<KEY>-<slug>.md`）+ 跨角色任务包（`agents/tasks/<task>.json`）**，任务包未覆盖的环节一律以本链路为准。

---

## 二、 安全基线与全局红线 (Security & Guardrails)

1. **安全编码基线**：严禁硬编码任何密钥、API Token 或密码（必须走环境变量或配置中心）；所有外部输入参数化查询防 SQL/命令注入；敏感接口校验数据归属防越权访问；前端富文本渲染必须 XSS 过滤。（规则与命令清单见 `.agent/rules/security-baseline.md`，修改安全门禁前先读 docs/quality/DECISIONS.md）。
2. **目录与索引隔离**：所有 Repomix 临时快照仅输出 `.tmp/`（已 gitignore），严禁提交 Git 仓库或放入 `docs/`。
3. **高危操作授权**：数据库破坏性迁移（DROP/TRUNCATE）、生产环境发布、批量删除 Jira Issue、强制推送前必须暂停并显式授权。
4. **文档一致性与规则自检（快捷指令“审计规则”）**：修改核心接口或 Schema 后同步更新 `docs/` 对应文档；收到“审计规则”自动检查本文件与项目规则的冗余、矛盾、过时项并输出精简建议。
5. **数据库变更四步闭环**（详见 `.agent/rules/db-schema-sync.md`）：涉及表结构新增/修改/删除时，DDL 与 COMMENT 落盘 `ops/mysql/init/` 或 `ops/mysql/migration/`、同步 `docs/architecture/data/DICTIONARY.md`、同步 `docs/diagrams/db-er.drawio`（含逻辑外键连线）、按 `docs/guides/notion-sync-guide.md` 更新 Notion 索引；缺任何一步不得宣称数据库变更完成。新建连库微服务必须自带 `db/migration/` 目录与专属 `spring.flyway.table`（`flyway_schema_history_<module>`），同一物理表只允许归属模块迁移（表归属 SSOT），`ops/mysql/init/` 为空库 Docker 全量基线。
6. **需求与产品文档同步红线**（详见 `.agent/rules/requirements-product-sync.md`）：功能/模块/需求口径变更必须核对 Notion 需求文档与产品文档 V1.0.1 并补 REQ/US/ACC/AC 条目；product_manager 唯一写者，其他单元只核对上报缺口；无 Notion 权限记 NOT_RUN 进 `docs/notes/notion-sync/sync.md`，缺核对不得宣称功能交付完成。
7. **技术架构文档同步红线**（详见 `.agent/rules/architecture-tech-doc-sync.md`）：服务模块上线/下线或服务级架构变更必须核对 Notion 02 分区服务级技术开发文档并同步 `docs/architecture/<task>/`（CURRENT/ADR）；solution_architect 唯一写者，其他单元只核对上报缺口；无 Notion 权限记 NOT_RUN 进 `docs/notes/notion-sync/sync.md`，缺核对不得宣称架构交付完成。
8. **Notion 同步红线**（详见 `.agent/rules/notion-doc-sync.md`）：所有单元每批交付完成前必须按分区×写者归属完成当批 Notion 同步三件套——files.json 条目、`docs/notes/notion-sync/sync.md` 批次记录、对应分区索引/结论行；无 Notion 权限记 NOT_RUN 进 sync.md，严禁静默遗漏；分区写者不在场时主控仅可代登记索引行/状态修正并在台账注明，不代写正文。

---

# ai-demo-v2 Project Instructions

## 项目定位（Enterprise Intelligence Hub）

ai-demo-v2 的核心定位是**企业智能中枢（Enterprise Intelligence Hub）**：面向企业统一建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力的综合智能平台。所有需求拆解、方案设计、实现交付与验收判断，先回答「这块产出服务哪项能力」，不偏离做无关功能。本段为全项目唯一口径，13 个执行单元共享，衍生描述以本段为准。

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
| 数据库迁移 | Flyway（全连库模块标配，独立历史表 `flyway_schema_history_<module>`，表归属 SSOT） | Boot BOM 管理 |
| 缓存 | Redis | 7.4 |
| 配置/注册中心 | Nacos | 3.1.1 |
| 消息 | RocketMQ | 5.3.4 |
| 检索 | Elasticsearch | 9.4.2 |
| 前端 | Vue 3 + Vite 8 + Element Plus + Pinia | Vue 3.5.x / Vite 8.0.x / Element Plus 2.13.7 / Pinia 3.0.x |
| 部署 | Docker Compose（K8s 清单留档不演进） | — |

约定：多模块微服务（2026-11-21 起，ADV-13），根 POM 聚合 `common`、`api/*`、`gateway/admin-gateway`（2026-11-27 新增 kb-service 端口 8092，2026-11-30 新增 ai-gateway-service 端口 8093、ai-agent-service 端口 8094、ontology-service 端口 8095），Sonar 按模块路径扫描；统一 MyBatis 禁 MyBatis-Plus；springdoc/knife4j 默认关闭，网关不路由 API 文档；JaCoCo 下限 1%（仅存量防回归基线，见测试双轨口径）、CycloneDX SBOM、ArchUnit 红线；版本/模块/中间件变更时同步更新本表与根 `pom.xml`。

## Project Tracking (Jira)

- Official tracker: Jira **ai-demo-v2** (Key `ADV`, projectId `10002`) https://beanchan123321.atlassian.net/jira/software/projects/ADV/boards；Jira MCP（mcp-atlassian）与本地深度 PRD（`docs/prd/`）配对使用（见 `.agent/rules/requirements-standards.md`）。
- 建 ADV 工单显式设置受托人，未指定默认创建者本人（SPEC-TASK-MANAGEMENT-09）；13 个执行单元按归口开工流转 In Progress、完成流转 Done（-10）；离线/不可达兜底保留 LOCAL 任务 ID 与同步 TODO，严禁编造 Jira Key。
- 需求类变更另建/挂 Story/Epic，深度规格落 `docs/prd/<KEY>-<slug>.md` 并回填 Jira-Key（-12）；测试/评审/验收发现的缺陷建 Bug 指派修复单元跟踪闭环（-13）；所有单元可读 Jira 工单与 Figma 设计源，Figma 编辑归 Design/Frontend 写域。

## Design Source (Figma)

- 官方设计源 **ai-demo-v2**：https://www.figma.com/design/HMQcM06vmEIs2vjctF2Hjo （fileKey `HMQcM06vmEIs2vjctF2Hjo`，team `team::1584278205356661083`）。
- 读/编辑一律走 Figma MCP（`get_design_context`、`get_screenshot`、`use_figma`），不为每个屏幕新建文件。

## Project Docs (Notion)

- 项目文档中心 **ai-demo-v2**：https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5?pvs=204 （pageId `41ec164a-7ba0-81eb-b830-f120b2292ea5`，Workspace: chan bean的工作空间）。
- 背景、阶段目标、决策、会议纪要挂此页子页；仓库保持可执行内容单一事实源，Notion 只做导航与结论，不建第二个 hub 页。

## Source Repository (GitHub)

- 代码仓库 **ai-demo-v2**：https://github.com/beanchan123321/ai-demo-v2 （owner `beanchan123321`，默认分支 `main`，private）；本地 checkout `C:\Users\Administrator\IdeaProjects\ai-demo`，remote `origin`。
- 全部代码、配置、文档变更落本仓库（commit + push main）。读文件/查历史用 GitHub tools（`get_file_contents`、`list_commits`、`search_code`）。

## Quality Baseline (v2)

- 门禁决策记录 `docs/quality/DECISIONS.md`（改 lint/安全门禁前先读）；工具链总表与验证证据 `docs/quality/TOOLCHAIN.md`。
- Stylelint 配置 `.stylelintrc.json`（`npm run lint:css`，空仓安全）；Token gate TOK-01 生效。
- Snyk 门 PR 依赖（`--severity-threshold=high`）；Trivy 门容器镜像（CRITICAL,HIGH，ignore-unfixed），不双挂 PR gate；CI 接线 `.github/workflows/quality.yml`（Snyk 需 repo secret `SNYK_TOKEN`；Trivy 扫 `ops/docker/Dockerfile` 构建镜像）。
- 可观测性：actuator + micrometer-prometheus，抓取 `/actuator/prometheus`，配置 `ops/prometheus/`；运行产物（JMeter/Playwright/测试结果）统一写 `.artifacts/`。
- 测试双轨口径：JaCoCo 1% 仅为仓库存量构建防回归下限；本次任务新增/修改的核心业务逻辑必须补齐正常、边界、异常三类单测，不得以 1% 空门槛宣称测试通过。分层边界：单元测试覆盖服务/Mapper 内部逻辑与异常分支，集成测试覆盖跨模块协作与配置装配，API 测试覆盖网关路由与统一响应契约，UI 测试覆盖页面四态与关键交互。

## 项目 memory（跨 AI 工具共享）

- 接到任务先读 `memory/INDEX.md` 按需读主题笔记；memory 是经验不是规范，与 docs/standards 冲突时以规范为准。
- 任务收尾把可复用经验写入 `memory/notes/<topic>.md` 并更新 INDEX.md（追加不覆盖他人条目；同目录唯一写者）。
- 部署/环境类记忆使用前必须重新核实；过期标注 DEPRECATED 并注明替代条目，不静默删除。

## Agent 执行体系（13 个执行单元）

本仓库 13 个执行单元自 2026-11-29（ADV-153）起不再使用独立 Agent 配置（Codex/Antigravity 双端一致禁用子 Agent）：主会话按 SPEC-ROUTING-MATRIX 逐文件归属责任单元，加载对应角色手册执行；写域、工具、Skills、Workflow 与规范关联以 agents/registry.json 为唯一事实源。

| 位置 | 作用 |
| --- | --- |
| `.agent/rules/` | Antigravity 自动触发规范入口（glob / model_decision 规则，内联 docs/standards 总则） |
| `.agent/skills/` | 仓库级技能源目录 |
| `.agents/skills/` | Codex 默认扫描路径的 Skills 镜像（由 `.agent/tools/sync_codex_skills.py` 普通文件复制同步，禁止软链） |
| `agents/README.md` | 13 单元索引、正式契约、配置与各自 18 项执行手册 |
| `agents/registry.json` | 任务责任、写域、工具、Skills、Workflow 和规范关联 |
| `agents/tools/` | 共享工具注册与使用手册；按任务选择，不全量执行 |
| `docs/standards/` | 79 份完整细则、18 份领域总则及生命周期，状态 APPROVED |
| `docs/agents/approvals/ADV-12-approved.json` | 本会话用户批准来源与生效内容 SHA256 |
| `docs/workflows/` | 12 类按需 Workflow 的 JSON 与执行说明 |
| `docs/references/` | 技术栈基线、目录地图、命令清单、任务包契约、DoD |
| Notion「ai-demo-v2」 | 项目文档中心与导航（pageId=`41ec164a-7ba0-81eb-b830-f120b2292ea5`）；仓库保持为可执行内容单一事实源 |

单元：Main Orchestrator、Requirements、Architecture、Design、Backend、Frontend、Code Quality、AI Test、Security、DevOps、Documentation、Acceptance、Data Engineer；controller / independent_acceptance 为旧任务包兼容别名。

协作约定：跨角色用任务包（`docs/references/task-contract.md`）交接；同目录同一时刻唯一写者；规范改进由指定写者整合、统一审核，已批准版本实质修改先建新 DRAFT；委派按顶部「强制委派与路由协议」常态授权执行，按任务最小调度，不默认启动全部单元。

验证与变更成比例：改到 agents 配置、规范结构、工作流或批准链资产时运行 `py -3 .agent/tools/verify_agents.py`；纯文档/任务包/经验笔记作者自审即可。无业务变更不运行 Maven、服务、浏览器、扫描或部署。作者自测，最终独立验收需未参与实现者。

决策权在执行方：用户安排的工作即视为授权，落地与收尾由执行单元或主控直接推进；仅高危、不可逆或超授权范围动作需事先确认（2026-11-21 Bean 指令）。

Git 写操作：2026-11-22 Bean 已授权常态 `git add/commit/push/merge`（推送 origin/main），收尾必须提交推送，不重复索要授权；主控记录用户原话、仓库、会话、HEAD 与精确文件摘要。`.codex/hooks.json` 已清空（移除 Hook 拦截，安全与授权改为自律执行）。不得绕过授权、提交密钥；删除文件、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。

本地工作契约和规范立即适用；新建 Agent 实例读新 TOML，已运行实例不宣称热加载。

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
