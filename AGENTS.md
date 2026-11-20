# ai-demo-v2 Project Instructions

## 技术栈基线（2026-11-20 对齐 IdeaProjects4/ai-demo）

根 `pom.xml` 是本项目技术栈的唯一事实源；新增依赖先收口到 `properties` / `dependencyManagement`，子模块不写版本。

| 层次 | 选型 | 版本 |
|---|---|---|
| JDK | OpenJDK | 25 |
| 后端框架 | Spring Boot | 4.1.2 |
| 微服务 | Spring Cloud / Spring Cloud Alibaba | 2025.1.2 / 2025.1.0.0 |
| AI | Spring AI（OpenAI 兼容协议接 DashScope） | 2.0.0 |
| 向量库 | Milvus（服务端 / Java SDK） | 2.4.17 / 2.5.8 |
| 数据访问 | 原生 MyBatis（不使用 MyBatis-Plus） | 4.0.1 |
| 数据库 | MySQL | 8.4.8 |
| 缓存 | Redis | 7.4 |
| 配置/注册中心 | Nacos | 3.1.1 |
| 消息 | RocketMQ | 5.3.4 |
| 检索 | Elasticsearch | 9.4.2 |
| 前端 | Vue 3 + Vite 8 + Element Plus + Pinia | Vue 3.5.x / Vite 8.0.x / Element Plus 2.13.7 / Pinia 3.0.x |
| 部署 | Docker Compose（K8s 清单留档不演进） | — |

约定：

- 工程形态：单模块，源码在根 `src/main/java` 的 `ai.demo.v2` 包下，启动类 `ai.demo.v2.AiDemoV2Application`，Sonar 按根目录扫描（`sonar-project.properties`）；`spring-boot-maven-plugin` 已启用，`package` 产出可直接 `java -jar` 的可执行 jar。
- 数据访问统一用 MyBatis（`mybatis-spring-boot-starter`），不引入 MyBatis-Plus 及其扩展包。
- 接口文档依赖（springdoc / knife4j）保留但默认关闭，网关不保留 `/v3/api-docs`、`/doc.html` 路由。
- 质量门禁：JaCoCo 覆盖率下限 1%（`verify` 生效），CycloneDX 生成 SBOM，ArchUnit 做架构红线。
- 版本升级、模块拆分或更换中间件时，同步更新本表与根 `pom.xml`，否则视为未完成。

## Project Tracking (Jira)

- This project's official tracker is the Jira space **ai-demo-v2** (key `ADV`) on `beanchan123321.atlassian.net`.
- Space URL: https://beanchan123321.atlassian.net/browse/ADV
- Cloud ID: `a2a12af0-0e85-4c0d-b937-68897004320a`
- Space type: team-managed software project (Kanban board), created 2026-11-20.

When doing work for ai-demo-v2, track tasks, bugs, and stories in the `ADV` Jira space via the Atlassian Rovo tools (e.g. `createJiraIssue`, `searchJiraIssuesUsingJql`) using the cloud ID above.

## Design Source (Figma)

- The project's official Figma file is **ai-demo-v2**: https://www.figma.com/design/HMQcM06vmEIs2vjctF2Hjo
- File key: `HMQcM06vmEIs2vjctF2Hjo`
- Team plan: `team::1584278205356661083` ("bean chan's team")

Use this file as the single design source for ai-demo-v2. Read or edit it with the Figma MCP tools (`get_design_context`, `get_screenshot`, `use_figma`) instead of creating new files for each screen.

## Project Docs (Notion)

- The project home in Notion is the **ai-demo-v2** page: https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5
- Page ID: `41ec164a-7ba0-81eb-b830-f120b2292ea5` (workspace "chan bean的工作空间")

Use this page as the project's doc hub: background, stage goals, decisions, and meeting notes go here (as sub-pages). Do not create a second ai-demo-v2 project page.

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
