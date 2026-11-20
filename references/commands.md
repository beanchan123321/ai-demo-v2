# 工具使用说明与命令清单

工作目录仓库根；按任务只检查必需工具，不全量probe。纯设计执行py -3 -X utf8 .agents/tools/verify_agents.py。机器源agents/tools/registry.json包含21项工具的版本、安装、用途、单元、场景、前置、参数、输出、错误和许可。实际快照.artifacts/agent-system/tools.json；MCP另记录当前会话真实调用。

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

命令：py -3 .agents/tools/verify_agents.py

成功：所有资产关联一致；失败：配置校验不证明业务通过。输入：agents/**、docs/standards/**、docs/workflows/**、.codex/agents/**、.agents/**。

### system-tests

命令：py -3 -m unittest discover -s quality/agent-system -p test_*.py -v

成功：有发现数且正/负用例通过；失败：失败保留日志。输入：.agents/tools/**、quality/agent-system/**。

### tool-probe

命令：py -3 .agents/tools/probe_tools.py

成功：逐工具报告 installed/broken/missing/unverified；失败：探测不代表服务已授权。输入：agents/tools/registry.json。

### docker-config

命令：docker compose config --quiet

成功：有 Compose 且配置有效；失败：本仓库暂无 Compose，不能声称通过。输入：ops/**。

## 任务执行入口

以下HEALTH/GATES是历史任务示例，不再直接派发；先核当前registry、规范摘要和写域，生成有效任务包。ADV-12-DESIGN.json是当前静态设计示例。

py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json

py -3 .agents/tools/run_task.py agents/tasks/ADV-12-HEALTH.json

py -3 .agents/tools/run_task.py agents/tasks/ADV-12-GATES.json

py -3 -X utf8 .agents/tools/verify_agents.py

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

Git写操作需要用户明确授权；主控记录真实用户原话、会话、仓库、HEAD、有效期和精确文件摘要，经Hook校验后直接本地add/commit。本次Bean已批准本地提交，push/merge未授权。禁止删除文件、生产发布/数据修改/破坏性设施操作和绕过Hook。授权使用说明见../docs/agents/hook-update/README.md。

运行器写.artifacts/agent-system/runs/<run>/manifest.json及逐命令stdout/stderr，含退出码、耗时、输入SHA256和未运行项；默认target报告复制到.artifacts归档，不改框架配置。缺工具或授权为BLOCKED，不能计PASS。

