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

- 工程形态：多模块微服务（2026-11-21 起，ADV-13），根 POM 为 pom 聚合，模块为 `common`、`api/{admin-api,admin-auth,admin-log}`、`gateway/admin-gateway`（自 v1 对齐迁移）；各服务源码在各自模块 `src/main/java` 下，Sonar 按模块路径扫描（`sonar-project.properties`）；`spring-boot-maven-plugin` 在各服务模块启用，`package` 产出可直接 `java -jar` 的可执行 jar。
- 数据访问统一用 MyBatis（`mybatis-spring-boot-starter`），不引入 MyBatis-Plus 及其扩展包。
- 接口文档依赖（springdoc / knife4j）保留但默认关闭，网关不保留 `/v3/api-docs`、`/doc.html` 路由。
- 质量门禁：JaCoCo 覆盖率下限 1%（`verify` 生效），CycloneDX 生成 SBOM，ArchUnit 做架构红线。
- 版本升级、模块拆分或更换中间件时，同步更新本表与根 `pom.xml`，否则视为未完成。

## Project Tracking (ONES)

- This project's official tracker is the ONES project **ai-demo-v2** (identifier ADV) at https://ones.cn/project/#/team/ZsznQusn/project/JVjXfvOqG2jpNYn4.
- projectID: JVjXfvOqG2jpNYn4; team UUID: ZsznQusn; created 2026-11-22 (Jira/Notion migration; legacy Jira ADV keys remain historical only).
- Issue types: 大型工作 JDpRTSpJ; 任务 FHBxTbRR; 需求 WQ4M52L8; 缺陷 AAHyEVgz; 子任务 3orE8juZ. Key fields: 描述 field002, 父工作项 field014.
- Track tasks, bugs, and stories via the ONES MCP tools (create_new_issue, query_issues_by_onesql, execute_issue_workflow) using the projectID above.
- When creating ADV issues, explicitly set the assignee; if the user does not specify an owner, assign the issue to the creator's own account by default (SPEC-TASK-MANAGEMENT-09).
- 13 个执行单元各有一个常驻大型工作作归口父单：main_orchestrator=ADV-1、product_manager=ADV-2、solution_architect=ADV-3、ui_ux_designer=ADV-4、java_developer=ADV-5、vue_developer=ADV-6、code_reviewer=ADV-7、ai_test_engineer=ADV-8、security_engineer=ADV-9、devops_engineer=ADV-10、tech_writer=ADV-11、acceptance=ADV-12、data_engineer=ADV-13（全部受托人 Bean）。单元相关工单统一归口到对应单元大型工作之下（Bean 2026-11-22 指令：不用模块，用大型任务）。
- Every executing unit follows the same ONES-first flow as the main orchestrator: before touching deliverable files, search ADV for duplicates (ONESQL), create or attach the work to the unit 大型工作 and a concrete 任務 under it, set an explicit assignee (default: creator's own account), transition to 进行中 when starting and 完成/已完成 when done (SPEC-TASK-MANAGEMENT-10). Offline/ONES-unavailable fallback: keep a LOCAL task id and a sync TODO in the task record; never fabricate an issue key.
- Requirement-type changes additionally create/attach a 需求 issue (WQ4M52L8, parent ADV-2) and maintain an iteration record at `docs/requirements/iterations/<task>/iteration.md` cross-referencing the issue key (SPEC-TASK-MANAGEMENT-12). Bugs found by testing/review/acceptance are filed as 缺陷 issues (AAHyEVgz) assigned to the fixing unit's account and tracked to closure (SPEC-TASK-MANAGEMENT-13). Every unit may read ONES work items and the Figma design source (`HMQcM06vmEIs2vjctF2Hjo`); Figma edits stay with Design/Frontend write domains. Context snapshots record the ONES issue keys and Figma nodes actually used, so document contexts stay connected (Bean 2026-11-23).

## Design Source (Figma)

- The project's official Figma file is **ai-demo-v2**: https://www.figma.com/design/HMQcM06vmEIs2vjctF2Hjo
- File key: `HMQcM06vmEIs2vjctF2Hjo`
- Team plan: `team::1584278205356661083` ("bean chan's team")

Use this file as the single design source for ai-demo-v2. Read or edit it with the Figma MCP tools (`get_design_context`, `get_screenshot`, `use_figma`) instead of creating new files for each screen.

## Project Docs (ONES Wiki)

- The project doc hub is the ONES Wiki space ai-demo-v2: https://ones.cn/wiki/#/team/ZsznQusn/space/WpG1JNn6
- spaceID: WpG1JNn6; home page: S9eYDFAn (created 2026-11-22, Jira/Notion migration).
- Use this space as the project's doc hub: background, stage goals, decisions, and meeting notes go here (as sub-pages). The repository stays the single source of truth for executable content; the Wiki carries navigation and conclusions. Do not create a second ai-demo-v2 hub page.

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
| `.agents/skills/` | 仓库级技能（Codex 自动发现） |
| `agents/README.md` | 13 单元索引、正式契约、配置与各自 18 项执行手册 |
| `agents/registry.json` | 任务责任、写域、工具、Skills、Workflow 和规范关联 |
| `agents/tools/` | 共享工具注册与使用手册；按任务选择，不全量执行 |
| `docs/standards/` | 79 份完整细则、18 份领域总则及生命周期，状态 APPROVED |
| `docs/agents/approvals/ADV-12-approved.json` | 本会话用户批准来源与生效内容 SHA256 |
| `docs/workflows/` | 12 类按需 Workflow 的 JSON 与执行说明 |
| `references/` | 技术栈基线、目录地图、命令清单、任务包契约、DoD |
| ONES Wiki「ai-demo-v2」 | 项目文档中心与导航（spaceID=WpG1JNn6）；本批仓库执行资产以已批准的本地版本为准，远端同步单独记录 |

单元：Main Orchestrator、Requirements、Architecture、Design、Backend、Frontend、Code Quality、AI Test、Security、DevOps、Documentation、Acceptance、Data Engineer。保留原 10 个稳定标识，新增 main_orchestrator 与 acceptance，2026-11-21 新增 data_engineer；controller / independent_acceptance 为旧任务包兼容别名。

协作约定：跨角色通过任务包（`references/task-contract.md`）交接；同一目录同一时刻唯一写者，公共文件串行。任何角色均可提出跨领域规范改进，由指定正文写者整合、统一审核；已批准版本后续实质修改先建立新 DRAFT。只有会话、用户或适用指令明确允许时才委派，不默认启动全部单元。

验证与变更成比例：机械校验只用于其守护的资产本身被修改时——改到 agents 配置、规范结构、工作流或批准链资产，运行 `py -3 .agents/tools/verify_agents.py` 做文件语法、引用、责任与批准摘要检查；纯文档、任务包、经验笔记或 ONES Wiki 产物不触发扫描，作者自审即可。无业务变更时不运行 Maven、服务、浏览器、安全扫描或部署。作者完成自测，最终独立验收需未参与该产物实现者，不能伪造独立通过。

决策权在执行方：用户安排的工作即视为授权，方案落地、路径取舍与收尾处理由执行单元或主控直接决定并推进，不因非必要事项回问用户；只有高危、不可逆或超出已授权范围的动作需要事先确认（2026-11-21 Bean 指令）。

Git 写操作需要用户明确授权；主控记录真实用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目常态 `git add/commit/push/merge`（默认推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。2026-11-22 Bean 指示移除 Hook 强制拦截（`.codex/hooks.json` 已清空），授权、密钥保护、v1 只读与破坏性操作确认改为 Agent 自律执行，不再由 PreToolUse 拦截；`docs/agents/hook-update/README.md` 为历史记录。不得绕过用户授权、提交密钥；未经单独明确授权不得删除文件、发布生产、修改生产数据或执行破坏性基础设施操作；v1 保持只读。

本地工作契约和规范立即适用；新建自定义 Agent 实例读取新 TOML，已运行实例不宣称热加载。配置生效、文件检查通过与全部角色业务能力实测分别报告。

2026-11-22 起 `.codex/hooks.json` 已清空（Bean 指示移除拦截），无需 `/hooks` 信任流程；如未来恢复 Hook 配置，首次使用需在 CLI 执行 `/hooks` 审核并信任。
文档入口：https://ones.cn/wiki/#/team/ZsznQusn/space/WpG1JNn6 （ONES Wiki · ai-demo-v2）
