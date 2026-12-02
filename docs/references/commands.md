# 工具使用说明与命令清单

工作目录仓库根；按QUICK / STANDARD / FULL选择最小检查，不全量probe。QUICK通常只读相关文件并做一项针对性检查；STANDARD执行适用lint/build/test；FULL才建立完整证据链和独立验收。机械校验只在其守护资产被改动时执行：改agents配置/规范结构/工作流/批准链资产才跑py -3 -X utf8 .agent/tools/verify_agents.py；纯文档、任务包、经验笔记不触发扫描。机器源agents/tools/registry.json保留工具详情，使用前只核当前任务需要的工具。

## 注册命令

### java-compile

命令：mvn -s .mvn/settings-v2.xml -q -DskipTests compile

成功：退出 0，类文件生成；失败：compile 不替代测试。输入：pom.xml、src/main/java/**。

### java-verify

命令：mvn -s .mvn/settings-v2.xml -q verify

成功：Surefire 有发现数，JaCoCo 达标，SBOM 生成；失败：保留首个错误，不改阈值。输入：pom.xml、src/main/java/**、src/test/java/**。

### lint-js

命令：npm run lint:js

成功：退出 0，warnings=0；失败：空源码不证明功能。输入：package.json、eslint.config.js、quality/**/*.js、.codex/hooks/*.mjs。

### lint-css

命令：npm run lint:css

成功：退出 0；记录是否空输入；失败：不代替 token 验收。输入：package.json、.stylelintrc.json、src/**/*.vue、src/**/*.css。

### e2e-list

命令：npm run test:e2e -- --list

成功：列出有效测试；失败：只证明发现，不是执行成功。输入：quality/playwright/**。

### health-smoke

命令：npm run test:e2e -- --grep AC-HEALTH --retries=0

成功：1 个健康断言通过 HTTP200 + UP；失败：404/401/DOWN/坏JSON 必须失败。输入：quality/playwright/**。

### health-regression

命令：node quality/agent-system/health-regression.mjs

成功：好响应通过，坏响应触发真实命令失败；失败：负例失败是预期，需外层确认。输入：quality/playwright/**、quality/agent-system/health-regression.mjs。

### api-smoke

命令：npm run test:api

成功：有效 API 请求与断言通过；失败：网络错误不可跳过。输入：quality/postman/**。

### system-verify

命令：py -3 .agent/tools/verify_agents.py

成功：所有资产关联一致；失败：配置校验不证明业务通过。输入：agents/**、docs/standards/**、docs/workflows/**、.codex/agents/**、.agent/**。

### route-audit

命令：py -3 .agent/tools/route_audit.py --files <deliverables.json>

成功：每个交付文件 MAPPED 唯一写域归属单元且与实际执行者一致；SELF-DONE 例外逐条登记理由。失败：UNROUTED（无归属）/MULTI（跨写域未拆分）/EXECUTOR-MISMATCH（执行者不匹配）必须先修复；结果留 .artifacts/agent-system/route-audit/。输入：agents/registry.json 写域、交付文件清单。见 SPEC-ROUTING-MATRIX-04。

### system-tests

命令：py -3 -m unittest discover -s quality/agent-system -p test_*.py -v

成功：有发现数且正/负用例通过；失败：失败保留日志。输入：.agent/tools/**、quality/agent-system/**。

### tool-probe

命令：py -3 .agent/tools/probe_tools.py

成功：逐工具报告 installed/broken/missing/unverified；失败：探测不代表服务已授权。输入：agents/tools/registry.json。

### docker-config

命令：docker compose config --quiet

成功：有 Compose 且配置有效；失败：本仓库暂无 Compose，不能声称通过。输入：ops/**。

### gitnexus-analyze

命令：powershell -NoProfile -File scripts/gitnexus.ps1 analyze

成功：退出 0，.gitnexus/ 索引与当前代码库同步（--index-only）；失败：检查锁库或 Node22 环境。输入：scripts/gitnexus.ps1、api/**、common/**、gateway/**、web/**。

### gitnexus-status

命令：powershell -NoProfile -File scripts/gitnexus.ps1 status

成功：输出 up-to-date；失败：stale 需先执行 gitnexus-analyze 刷新索引。输入：scripts/gitnexus.ps1、.gitnexus/**。

### gitnexus-detect-changes

命令：powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all

成功：退出 0 且输出 Changes/Affected processes/Risk level；失败：退出 2 为 HIGH/CRITICAL/UNKNOWN 需人工确认。输入：scripts/gitnexus.ps1、.gitnexus/**、变更源码。

### quality-run-all

命令：powershell -NoProfile -File scripts/quality-run-all.ps1 [-Mode Quick|Standard|Full]

- `Quick`（`npm run quality:quick`，日常开发 ~5-15s）：按 `git status` 自动增量，只跑 `GW-SEC` + 改动文件 `ast-grep` + 受影响模块 `test-compile` + 有前端改动才跑 Lint + 有治理改动才跑 `verify_agents.py`。
- `Standard`（`npm run quality:standard`，提交/PR 前 ~30-90s）：`GitNexus detect-changes` + 安全三件套 + 受影响模块 `mvn test` + 前端 Lint + `verify_agents.py`。
- `Full`（`npm run quality:all`，发布/验收前）：全量 7 步（含 `mvn verify` + `vue-review` + SonarCloud）。

成功：对应模式无阻断失败，报告落 `.artifacts/quality-reports/summary.md`。失败：退出非 0，按日志修复阻断项。输入：scripts/quality-run-all.ps1 及各阶段门禁资产。

## 任务执行入口

以下HEALTH/GATES是历史任务示例，不再直接派发；先核当前registry、规范摘要和写域，生成有效任务包。ADV-12-DESIGN.json是当前静态设计示例。

py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json

py -3 .agent/tools/run_task.py agents/tasks/ADV-12-HEALTH.json

py -3 .agent/tools/run_task.py agents/tasks/ADV-12-GATES.json

py -3 -X utf8 .agent/tools/verify_agents.py

run_task只执行包内注册命令；--commands选择子集，不接受任意shell；失败即停，记录not_run。--base-url限无凭据HTTP loopback并确认归属。

## 扫描与外部工具

以下为可用后的调用，本轮未安装不得宣称执行：

- gitleaks git --report-format json --report-path .artifacts/security/gitleaks.json
- semgrep scan --config security/semgrep --json --output .artifacts/security/semgrep.json
- snyk test --all-projects --severity-threshold=high --json-file-output=.artifacts/security/snyk.json
- trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 --format json --output .artifacts/security/trivy.json ai-demo-v2:local
- promtool check config ops/prometheus/prometheus.yml
- promtool check rules ops/prometheus/alert_rules.yml
- docker version
- docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .

先检查版本、规则、配置、目录、镜像、漏洞库与环境凭据；Snyk管依赖PR，Trivy管镜像，沿用D-02；不新增双重门禁。Semgrep规则目录不存在，必须先起草评审；Gitleaks如不支持git子命令，读--help选择已确认兼容调用。JMeter先读scripts/run-jmeter.ps1参数，确认目标/线程/时长预算。

MCP使用当前发现的schema：Jira search/createJiraIssue/editJiraIssue，cloudId a2a12af0-0e85-4c0d-b937-68897004320a，projectKey ADV；Notion fetch/update_page更新现有项目，保留历史；Figma先读技能和官方文件，以真实schema调用get_design_context/get_screenshot/use_figma，写入需对应授权。

## 权限与证据

Git写操作需要用户明确授权；Bean 已于 2026-11-22 授权主控与项目常态 add/commit/push/merge：任务收尾必须以明确的 git add/commit 提交并推送 origin/main，提交路径需排除用户既有改动。Hook 已移除，授权、密钥、删除与生产保护由 Agent 自律执行。

运行器写.artifacts/agent-system/runs/<run>/manifest.json及逐命令stdout/stderr，含退出码、耗时、输入SHA256和未运行项；默认target报告复制到.artifacts归档，不改框架配置。缺工具或授权为BLOCKED，不能计PASS。

## GitNexus 图谱命令（由根 AGENTS.md 下沉）

- **索引刷新**：`npm run graph:analyze` 或 `node .gitnexus/run.cjs analyze --index-only`（正常由 `.git/hooks/post-commit` 自动刷新）。
- **改前影响分析**：MCP `impact({target: "symbolName", direction: "upstream"})` 或 CLI `node .gitnexus/run.cjs impact "symbolName" --direction upstream --repo .`（亦可通过 `scripts/gitnexus.ps1` 调用 `context` / `impact`）。
- **改后变更检测**：MCP `detect_changes({scope: "all"})` 或 CLI `node .gitnexus/run.cjs detect-changes --scope all --repo .`（回归对比可用 `scope: "compare", base_ref: "main"`）；`partial: true` 或 `truncated: true` 必须重跑，不得视作通过。
- **概念/符号/污点查询**：`query({search_query: "concept"})`、`context({name: "symbolName"})`、安全污点 `explain({target: "fileOrSymbol"})`；`risk: UNKNOWN` 须用文本检索二次确认调用方，不得直接放行；HIGH/CRITICAL 风险须显式警告且不得豁免；重命名符号用 `rename`。
- **图谱资源 URI**：`gitnexus://repo/ai-demo-v2/context`、`/clusters`、`/processes`、`/process/{name}`。

