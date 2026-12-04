# ai-demo-v2 工具链清单

> 来源：v1 `C:\Users\Administrator\IdeaProjects4\ai-demo`（只读参考）+ 本轮新增的 9 项。
> 原则：**v1 只抄不改**；v2 的每一项都要"本地一条命令跑通"，并挂到 CI 或质量链上。
> 最后核对：2026-11-20。

## 一、清单总表

| 分类 | 工具 | 用途 | 集成方式 | 绑定位置 | 入口命令 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| 安全检测 | Snyk | 依赖漏洞扫描 | CLI / CI | `.github/workflows/quality.yml` → `snyk-dependency`（仅 PR） | `snyk test --all-projects --severity-threshold=high` | 已接入，待 `SNYK_TOKEN` |
| 安全检测 | Trivy | 镜像漏洞扫描 | CI | `.github/workflows/quality.yml` → `trivy-image`（push main） | 由流水线执行 | 已接入，待首次 push 验证 |
| 自动化测试 | Playwright | 前端 E2E | CLI | `quality/playwright/` | `npm run test:e2e` | 已接入，待应用页面 |
| 接口测试 | Postman (newman) | API 回归、接口调试 | CLI | `quality/postman/` | `npm run test:api` | 已跑通 |
| 单元测试 | JUnit 5 + JaCoCo | Java 单测与覆盖率门禁 | 原生代码执行 | `pom.xml`（surefire + jacoco 0.8.16） | `mvn -s .mvn/settings-v2.xml verify` | 已跑通 |
| 前端质量 | ESLint | Vue/JS 规范检查 | CLI | `eslint.config.js`（flat config） | `npm run lint:js` | 已跑通 |
| 前端质量 | Stylelint | CSS/SCSS/Vue 样式规范 | CLI | `.stylelintrc.json` + `.stylelintignore` | `npm run lint:css` | 已跑通 |
| 性能测试 | JMeter | 并发、压力测试 | CLI | `quality/jmeter/` + `scripts/run-jmeter.ps1` | `pwsh scripts/run-jmeter.ps1` | 已跑通 |
| 部署运维 | Docker | 容器构建与运行验证 | CLI | `ops/docker/Dockerfile` + `.dockerignore` | `docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .` | 已跑通 |
| 监控运维 | Prometheus | 指标抓取与告警规则 | API / 配置文件 | `ops/prometheus/` | `promtool check config` | 已校验 |
| 静态分析 | SonarQube（本地） | 全仓代码质量、覆盖率与门禁回传 | CLI / CI | `sonar-project.properties` + `scripts/sonar-scan.ps1` + `quality.yml` | `pwsh scripts\sonar-scan.ps1` | 全仓已纳管，`adv152-max` 生效且当前未通过（存量债务，见下方证据） |
| 制品溯源 | CycloneDX | SBOM 生成 | Maven 插件 | `pom.xml`（package 阶段） | 随 `verify` 产出 `target/bom.json` | 已跑通 |
| 文档交付 | Docusaurus | 技术文档站 | CLI | 规划中：`website/docs` | — | **本期不同步** |

## 二、验证证据（2026-11-20 实测）

| 工具 | 证据 |
| --- | --- |
| JUnit 5 + JaCoCo | `Tests run: 1, Failures: 0, Errors: 0`；`All coverage checks have been met`；报告 `target/site/jacoco/jacoco.xml` |
| ESLint | `npm run lint:js` exit 0（当前无前端源码，规则已就位） |
| Stylelint | 空仓库 `npm run lint:css` exit 0；探针 `a{color:#FFFFFF;}` 触发 `color-hex-length`、exit 1（探针已清理） |
| Playwright | `npx playwright test -c quality/playwright --list` 列出 2 个用例 |
| Postman | newman 对本地 SonarQube 跑通：`baseUrl=http://localhost:9000`、`healthPath=/api/system/status`，exit 0 |
| JMeter | 1 线程 × 5s 冒烟，生成 `report-*/index.html` |
| Docker | `ai-demo-v2:local` 构建成功（476MB），容器 `Up`，`/actuator/health` = 200 / `UP` |
| Prometheus | `promtool check config` → `SUCCESS`（1 个规则文件、2 条规则） |
| SonarQube | `ANALYSIS SUCCESSFUL`，项目 `beanchan123321_ai-demo-v2`：http://localhost:9000/dashboard?id=beanchan123321_ai-demo-v2 |
| CycloneDX | `target/bom.json`（CycloneDX 1.5，288 个组件） |

### 补充证据（ADV-152 批次2，2026-11-29）

| 工具 | 证据 |
| --- | --- |
| sonarqube-cli secrets | `sonar analyze secrets api\ gateway\`（v1.13.1，本地登录后）→ No secrets found（16.1s） |
| SonarQube（本地）复扫 | `scripts/sonar-scan.ps1 -ProjectKey ai-demo-v2`（含测试 verify + sonar-scanner）→ ANALYSIS SUCCESSFUL（ce task d1b47f04，基于 commit 2cf6b4f）；BLOCKER 0 / CRITICAL 148 / MAJOR 4168，批次3/4 目标见 memory/notes/adv152-sonar-batch2-187-files.md |

## 三、门禁分工（避免重复卡点）

### Sonar 全仓纳管证据（ADV-191，2026-12-04）

扫描入口：`pwsh scripts/sonar-scan.ps1`（构建 → 前端 lcov → classpath → 扫描 → 门禁等待）。

| 项 | 实际值 |
| --- | --- |
| 服务器 / 项目 | `http://localhost:9000` / `beanchan123321_ai-demo-v2` |
| 质量门禁 | `adv152-max`（未降低，未排除源码） |
| 分析 ID（最终） | `61dd2501-42a8-4c1a-94ee-1dedf8a1d838` |
| Revision | `dcadde5a192657dd3a1d2dfdbb67178036a70c1d` |
| 纳管文件数 / 代码行 | 1013 / 121340 |
| 语言覆盖 | Java 12 模块（main+test）、9 个前端应用、`shared`、`web/build`、`ops`、`scripts`、`quality` 工具链；13 个 `Dockerfile.*` 由 Docker 分析器识别 |
| 前端类型程序 | 9 个 `tsconfig.json` 全部成功建立 TypeScript 程序 |

**门禁结论：`ERROR`（存量债务，非配置问题）**

| 条件 | 实际 | 阈值 | 结论 |
| --- | ---: | --- | --- |
| 全量 Reliability | 5 | > 1 | 失败 |
| 全量 Security | 4 | > 1 | 失败 |
| 全量覆盖率 | 30.6% | < 90% | 失败 |
| 全量重复率 | 5.7% | > 1% | 失败 |
| 新代码覆盖率 | 100.0% | < 90% | 通过 |
| 新代码 Blocker/Critical/Major/总数 | 0 / 0 / 0 / 0 | > 0 | 通过 |
| 新代码 Security/Reliability/Maintainability | 1 / 1 / 1 | > 1 | 通过 |
| 新代码重复率 | 0.0% | > 1% | 通过 |

全量问题分布：Blocker 102、Critical 1813、Major 9280、Minor 30643、Info 131，合计 41969。

**新代码口径说明**：项目新代码周期为 `PREVIOUS_VERSION`，`sonar.projectVersion` 取提交短 SHA，因此“新代码”窗口等于最近一次提交的改动；全量条件始终覆盖全仓。本任务新增的 `scripts/sonar-web-coverage.mjs` 已重构为可测试模块并补 `web/tests/sonar-web-coverage.spec.js`，本地 Node 覆盖率 91/94 行（96.8%），新代码违规与重复率均为 0。

| 阶段 | 谁把关 | 说明 |
| --- | --- | --- |
| 提交前 | ESLint / Stylelint / 单测 | 本地 `npm run lint`、`mvn verify` |
| PR | Snyk（依赖）+ 单测覆盖率 + Sonar | 只有 Snyk 看依赖漏洞，Trivy 不进 PR |
| 合并 main | Trivy（镜像） | 运行时视角，含 OS 包与基础镜像 |
| 运行期 | Prometheus + 告警规则 | `AiDemoV2Down`、`AiDemoV2HighErrorRate` |

## 四、待补的外部条件

| 事项 | 影响 | 处理 |
| --- | --- | --- |
| GitHub secrets `SNYK_TOKEN` | 未配置时 Snyk 作业只打 notice 跳过 | 在仓库 Settings → Secrets 添加后自动生效 |
| 业务页面/接口尚未落地 | Playwright、Postman 只有冒烟用例 | 页面与接口就绪后补真实用例 |
| 中间件未接入 | 骨架期关闭 Nacos、JDBC 自动装配，Redis 健康检查关闭 | 接入时删除 `application.yml` 中对应开关 |
| Maven 全局镜像 TLS 失败 | 裸 `mvn` 会 502 | 统一 `mvn -s .mvn/settings-v2.xml ...` |
