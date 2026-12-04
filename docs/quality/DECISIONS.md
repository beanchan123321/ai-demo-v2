# 质量门禁决策（ai-demo-v2）

> **参考源（只读）**：`C:\Users\Administrator\IdeaProjects4\ai-demo`（v1 ai-demo）。本文引用其中的 BLD-04 等结论仅作比对，v1 文档不做任何修改；v2 的生效口径以本文件为准。

## D-01 Stylelint 引入（2026-11-20）

**背景**：v1 仓库 `docs/07-quality-security/QUALITY_DETECTION.md` 登记「Stylelint 已拍板不引入（BLD-04）」，样式约束由令牌门禁（TOK-01）+ 评审承担。

**决策**：v2 引入 Stylelint，BLD-04 口径修订为「v1 不引入 / v2 引入」。令牌门禁（TOK-01）**保留**，两者并行不替代。

**分工**：

| 手段 | 管什么 | 不管什么 |
| --- | --- | --- |
| 令牌门禁 TOK-01 | 设计系统约束：颜色/间距/字号必须来自令牌 | 语法与写法问题 |
| Stylelint | 语法与写法：hex 长度、重复声明、简写冗余、未知属性、无效值 | 是否用了设计令牌 |

**落地**：

- 配置：`.stylelintrc.json`（extends `stylelint-config-standard` + `stylelint-config-recommended-vue`，支持 Vue SFC 的 `<style>`）
- 入口：`npm run lint:css`（含 `--allow-empty-input`，空仓库不报错）；`npm run lint:css:fix`
- 范围：`src/**/*.{css,scss,vue}`，排除 `node_modules/ dist/ target/ coverage/`
- CI：`.github/workflows/quality.yml` 的 `stylelint` 作业，PR 与 push 均执行

**定向豁免**（有理由，非放宽门槛）：

| 规则 | 处置 | 理由 |
| --- | --- | --- |
| `selector-class-pattern` | 关闭 | 设计系统类名与 BEM/camel 混用，强制 kebab 会产生大面积误报 |
| `custom-property-pattern` | 关闭 | 复用 Element Plus 等依赖的 `--el-*` 命名，前缀非本仓库控制 |
| `no-descending-specificity` | 关闭 | Vue scoped 样式天然按组件拆分，跨文件层叠排序误报率高 |

**验证记录（2026-11-20）**：

- 空仓库执行 `npm run lint:css` → exit 0
- 探针 `a{color:#FFFFFF;}` → 报 `color-hex-length`，exit 1，探针已清理

## D-02 漏洞门禁分工：PR 用 Snyk、镜像用 Trivy（2026-11-20）

**背景**：Snyk 与 Trivy 都能扫依赖漏洞。若同时作为 PR 门禁，会出现重复报错，且两者 CVSS 口径不同，开发者无法判断以谁为准。

**决策**：

| 阶段 | 工具 | 视角 | 阻断阈值 |
| --- | --- | --- | --- |
| PR（依赖变更） | Snyk | 开发者视角，修复建议可直接采用 | `--severity-threshold=high` |
| 镜像（构建产物） | Trivy | 运行时视角，含 OS 包与基础镜像 | `CRITICAL,HIGH`，`ignore-unfixed=true` |

**落地**：`.github/workflows/quality.yml`

- `snyk-dependency`：仅 `pull_request` 触发；仓库 secrets 未配置 `SNYK_TOKEN` 时输出 notice 并跳过，不阻断
- `trivy-image`：`push`（main）与 `workflow_dispatch` 触发；检测到 `ops/docker/Dockerfile` 才构建并扫描，否则 notice 跳过

**前置条件**：仓库 secrets 添加 `SNYK_TOKEN`。镜像侧已落地 `ops/docker/Dockerfile`（2026-11-20 构建通过），push 到 main 后 Trivy 作业即真实执行。

**后续**：v1 仓库继续用 Trivy 做 SCA 与镜像扫描，不追平 Snyk，避免存量改造。

## D-03 资产与产物的目录约定（2026-11-20）

**背景**：工具越多，根目录越容易变成杂物间：`.jmx`、报告目录、`.log`、扫描缓存混在源码旁边，找东西全靠记忆。

**决策**：按"源码 / 构建入口 / 文档 / 质量资产 / 运维资产 / 脚本 / 产物"七类分家。

| 类别 | 位置 | 放什么 | 不放什么 |
| --- | --- | --- | --- |
| 源码 | `src/` | Java 代码与资源 | 测试资产、报告 |
| 构建与规范入口 | 根目录 | `pom.xml`、`package.json`、`eslint.config.js`、`.stylelintrc.json`、`sonar-project.properties` | 工具专属大件 |
| 文档 | `docs/` | 清单、决策、规范 | 报告与二进制 |
| 质量资产 | `quality/` | Playwright 配置与用例、Postman 集合、JMeter 计划 | 运行产物 |
| 运维资产 | `ops/` | `docker/Dockerfile`、`prometheus/` 抓取与告警 | 本地数据卷 |
| 脚本 | `scripts/` | 一键入口（`sonar-scan.ps1`、`run-jmeter.ps1`） | 业务逻辑 |
| 产物 | `.artifacts/`（gitignore） | JMeter/Playwright 报告、`.jtl`、`.log`、Sonar `.scannerwork` | 任何需要入库的东西 |

**为什么根目录还留 `.stylelintrc.json` / `eslint.config.js` / `sonar-project.properties`**：这些工具默认在项目根找配置文件，挪走要额外加参数、且 IDE 与 CI 都要同步改，收益低于成本；它们属于"配置入口"，不算资产。

**验证**：整理后根目录只剩构建/规范入口、`src`、`docs`、`quality`、`ops`、`scripts`、`.github`、`.mvn`、`.artifacts`（gitignore）、IDE 目录与 `.env.quality.local`（gitignore）。

## D-04 Sonar 全仓纳管与最高级别门禁（2026-12-04）

**背景**：原 `sonar-project.properties` 只覆盖 Java 主代码，`web/apps/*`、`web/packages/shared`、`ops`、`scripts`、`quality` 工具链均未进入 Sonar；项目还绑定在默认规则集上，扫描结果不能代表全仓质量。

**决策**：

| 项 | 口径 |
| --- | --- |
| 扫描目标 | 本地 SonarQube Server `http://localhost:9000`，项目 `beanchan123321_ai-demo-v2`；CI 通过 `SONAR_HOST_URL` 指向可达实例 |
| 代码范围 | Java 12 模块（main + test）、`web/apps/*/src`、`web/packages/shared`（src + tests）、`ops`、`scripts`、`quality/{agent-system,ai,playwright,security}` |
| 规则集 | 各语言绑定 `adv152-max-*`：Java 776、JS 533、TS 552、CSS 52、HTML 96、Docker 28、Python 452、XML 37、Secrets 30 条 |
| 质量门禁 | `adv152-max`：新代码与全量均要求 Blocker/Critical/Major 为 0、Security/Reliability/Maintainability 为 A、覆盖率 ≥ 90%、重复率 ≤ 1%、Hotspots 100% 已审核 |
| 覆盖率 | Java 用 JaCoCo XML；前端用 Node test runner 生成 lcov（`scripts/sonar-web-coverage.mjs`） |
| 执行入口 | 本地 `pwsh scripts/sonar-scan.ps1`；CI `.github/workflows/quality.yml` 的 `sonar` 作业 |

**失败即阻断**：扫描配置开启 `sonar.qualitygate.wait=true`；CI 缺少 `SONAR_TOKEN` 直接失败，门禁未通过同样失败，不再以 notice 跳过。

**排除项**：构建产物、依赖、报告、文档治理数据、本机真实环境文件；`ops/.env` 与 `ops/prometheus/my.cnf` 不进入扫描。

**已知限制**：当前 SonarQube 没有 PowerShell、Shell、SQL 分析器，这三类文件仍按仓库规范管理，但不产生 Sonar 规则结论；JSON/YAML 的 `adv152-max-*` 规则集当前为 0 条，只做文件级纳管。

**验证**：全量扫描结果、分析 ID 与门禁逐项结论记录在 `docs/quality/TOOLCHAIN.md` 的证据表。

## D-05 停用三条自相矛盾的 JS/TS 规则（2026-12-04）

**背景**：`adv152-max-js` / `adv152-max-ts` 全量启用后，扫描出现三条规则自身无法执行的结论，与代码质量无关：

| 规则 | 现象 | 结论 |
| --- | --- | --- |
| `S3723`（`trailing-comma`） | 要求尾逗号，但该规则已被 Sonar 标记为废弃 | 规则不可执行 |
| `S1537`（`comma-dangle`） | 禁止尾逗号，与 `S3723` 直接冲突 | 同文件无法同时满足 |
| `S1451`（`file-header`） | `headerFormat` 为空，已按要求添加注释的文件仍报 BLOCKER | 误报 |

**决策**：仅在 JS/TS 质量配置中停用这 6 条对应规则（`javascript:S3723`、`javascript:S1537`、`javascript:S1451`、`typescript:S3723`、`typescript:S1537`、`typescript:S1451`）。

**边界**：

- 质量门禁 `adv152-max` 未修改，阈值、新代码与全量条件全部保留。
- 未新增任何源码排除；停用只针对上述规则 ID，不涉及 `sonar.exclusions`。
- 停用后规则数：`adv152-max-js` 530 条、`adv152-max-ts` 549 条（原 533 / 552）。

**后续**：Sonar 修复 `S1451` 的 `headerFormat` 空值行为，或发布可执行的尾逗号规则后，重新评估是否恢复。
