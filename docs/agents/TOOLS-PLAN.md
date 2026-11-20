# 共享工具规划与使用手册

状态：APPROVED；版本1.0.0；任务ADV-12；截至2026-11-20。本文工具使用规则已批准并整合到agents/tools/MANUAL.md和registry.json；本轮不安装、不升级、不运行新业务验证。20个现有注册项统一复用；Sonar是已有质量平台能力补充，见末节，未为数量引入新产品。

## 事实和使用规则

安装、可执行、已认证、目标可用、扫描成功、任务验收是六种不同状态。历史版本见.artifacts/agent-system/tools.json；JMeter绝对路径版本检查更正了旧PATH探测误报。所有候选命令先用所选版本help核参，示例不等于已运行。命令中的产物目录先在获准的验证阶段建立，结果写.artifacts/agent-system/<task>/<run>/，构建原生target报告保留并在manifest登记。

外部官方技术检索本会话返回503 no_available_account，未获取到可核验页面；不声称下列未安装工具已被本机验证或最新官方认证。实施前读取安装版本的help与许可文件。Snyk/Trivy门禁沿用docs/quality/DECISIONS.md。

## repository · Git / ripgrep

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查） |
| 用途/适用场景 | 目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| 版本和前置要求 | 复用已安装版本，历史读取支持所用参数；不自动升级。 |
| 安装方案 | 缺失时从组织已批准的 Git for Windows / ripgrep 官方发行包选择固定版本，校验来源与摘要后放入批准的工具目录；本阶段不安装。 |
| 输入参数 | 仓库根为cwd；rg路径和模式；git diff只读取已有变更，不含凭据文件。 |
| 输出解析 | Git退出0表示命令执行；rg退出0有匹配、1无匹配、2执行错误。无匹配是待分析信息。 |
| 错误处理 | 路径错误/非仓库先核对cwd；大输出缩小范围。不能用git reset/checkout清理他人改动。 |
| 替代方案及限制 | 已授权的本地文件API可读相同文件；不能替代历史diff审查。 |
| 许可证及限制 | Git GPL-2.0；ripgrep MIT/Unlicense；核对所用发行包。 |

检查方法：

~~~powershell
Get-Command git,rg -ErrorAction SilentlyContinue
git --version
rg --version
~~~

调用示例（本阶段仅供审阅）：

~~~text
git status --short
git diff --stat
rg -n "health|actuator" src quality
rg --files docs/standards
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## python · Python

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 3.13.1；Windows py -3 可用 |
| 用途/适用场景 | 任务包、命令运行器、资产校验和单元测试的运行时。 |
| 版本和前置要求 | 现有治理脚本要求Python >=3.11；使用已核实解释器。 |
| 安装方案 | 优先现有解释器；若缺失，使用组织批准的Python 3.11+发行包，先核架构与py启动器；不为治理安装第三方包。 |
| 输入参数 | UTF-8 JSON任务包，仓库路径；标准库脚本不接受任意shell文本。 |
| 输出解析 | 退出码+JSON status/errors；类型异常不得被误认为业务失败。 |
| 错误处理 | py不存在可用已确认python.exe替代并记录路径；不能把版本探测当脚本通过。 |
| 替代方案及限制 | Windows python.exe须验证sys.version和所用路径；不能用其他语言重写后假称同一验证。 |
| 许可证及限制 | PSF-2.0；第三方包各自许可。 |

检查方法：

~~~powershell
Get-Command py -ErrorAction SilentlyContinue
py -3 --version
~~~

调用示例（本阶段仅供审阅）：

~~~text
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## maven · Apache Maven

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 3.9.9，mvn -v 实际Java25.0.1 |
| 用途/适用场景 | 编译、单元测试、JaCoCo、CycloneDX SBOM和可执行jar；适用Backend/AI Test/Code Quality/DevOps/Architecture。 |
| 版本和前置要求 | 以pom的JDK25和插件要求为准；.mvn/settings-v2.xml；不改依赖版本。 |
| 安装方案 | 复用Maven3.9.9；缺失时固定Apache官方3.9系列兼容版，校验包；下载/缓存和镜像问题单独处理，不静默升级插件。 |
| 输入参数 | 根POM、settings、本任务源码/资源/测试；-DskipTests只能证明编译。 |
| 输出解析 | 检查退出码、Surefire发现数/失败数、JaCoCo XML、SBOM。当前仅1个单测；Failsafe/ArchUnit未真正接线。 |
| 错误处理 | 依赖解析失败标环境；编译/断言失败交源文件写者；不得跳测试、降1%门槛替代verify。 |
| 替代方案及限制 | 无wrapper时不虚构mvnw；IDE构建仅作诊断，不能替代相同Maven门禁。 |
| 许可证及限制 | Apache-2.0；生成SBOM还须包含依赖许可证事实。 |

检查方法：

~~~powershell
mvn -v
Test-Path -LiteralPath .mvn/settings-v2.xml
Test-Path -LiteralPath pom.xml
~~~

调用示例（本阶段仅供审阅）：

~~~text
mvn -s .mvn/settings-v2.xml -q -DskipTests compile
mvn -s .mvn/settings-v2.xml -q verify
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## java-runtime · JDK / java

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | JAVA_HOME的Oracle Java25.0.1可用；PATH java损坏（旧jre7/jvm.cfg） |
| 用途/适用场景 | 启动本地真实jar、JMeter和诊断运行时。 |
| 版本和前置要求 | POM目标25；本地显式解析JAVA_HOME/bin/java.exe，不能降到21/17。 |
| 安装方案 | 先修正当前进程的工具路径，不擅自改系统PATH；若需发行版变更，提交兼容性与许可方案后由用户决定。 |
| 输入参数 | 明确绝对java路径、已构建jar、loopback端口、禁业务外联配置。 |
| 输出解析 | 版本stderr+退出码、启动日志、健康与指标；进程存在不代表ready。 |
| 错误处理 | PATH故障不判应用失败；使用已验证JAVA_HOME仍失败则保留日志。关闭仅本任务启动的进程。 |
| 替代方案及限制 | 兼容JDK25须先核许可与项目约束；不把JRE21降级当修复。 |
| 许可证及限制 | 本机是Oracle Java(TM)，不能直接写成OpenJDK GPL许可；发行版使用条款待组织核验。 |

检查方法：

~~~powershell
Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin/java.exe")
& (Join-Path $env:JAVA_HOME "bin/java.exe") -version
~~~

调用示例（本阶段仅供审阅）：

~~~text
& (Join-Path $env:JAVA_HOME "bin/java.exe") -version
# jar启动仅在本地验证阶段使用已确认的完整文件名和配置；见端到端计划
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## npm · Node.js / npm

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | Node22.14.0；npm10.9.2 |
| 用途/适用场景 | 复用项目锁定的质量工具和npm scripts；不另装全局同类工具。 |
| 版本和前置要求 | 按package-lock与当前Node22运行；没有Vue build/typecheck脚本。 |
| 安装方案 | node_modules缺失且进入实施阶段后才使用npm ci；脚本执行/网络权限依任务约束。新增包先核必要性、版本、许可和审批。 |
| 输入参数 | 仓库package/lock、现有scripts；不要猜npm run build/test/typecheck。 |
| 输出解析 | 脚本退出码与底层报告；列出脚本只证明存在。 |
| 错误处理 | lock不同步先报告，不用npm install重写lock绕过；Node不兼容先核要求。 |
| 替代方案及限制 | 可直接node执行已安装CLI；记录argv相同与输出差异。 |
| 许可证及限制 | Node多许可（含MIT）；npm Artistic-2.0，依实际发行包核验。 |

检查方法：

~~~powershell
node --version
npm --version
Get-Content -LiteralPath package.json
Test-Path -LiteralPath package-lock.json
~~~

调用示例（本阶段仅供审阅）：

~~~text
npm run
npm run lint:js
npm run lint:css
npm run test:e2e -- --list
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## eslint · ESLint

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 10.15.0已安装；全量lint历史结果FAIL（Hook内4处） |
| 用途/适用场景 | JS/Vue规则检查；Code Quality/Frontend共享。 |
| 版本和前置要求 | 复用eslint.config.js和已锁版本；不用--fix修改评审对象。 |
| 安装方案 | 复用npm ci锁定安装；不新增第二套lint。 |
| 输入参数 | 当前配置和扫描文件；警告阈值0；基线与新增分开记。 |
| 输出解析 | JSON filePath/messages/ruleId/line/severity；退出0无违规、1违规、2配置/内部问题（以安装版本帮助为准）。 |
| 错误处理 | 受保护Hook违规保留失败，由用户手工改；不能ignore全文件或关规则刷绿。 |
| 替代方案及限制 | 局部扫描可帮助定位；不能替代全量门禁。 |
| 许可证及限制 | MIT；插件另核。 |

检查方法：

~~~powershell
Test-Path -LiteralPath node_modules/eslint/bin/eslint.js
node node_modules/eslint/bin/eslint.js --version
~~~

调用示例（本阶段仅供审阅）：

~~~text
npm run lint:js
# 需要JSON报告时，先建立本任务产物目录
node node_modules/eslint/bin/eslint.js . --max-warnings 0 --format json --output-file .artifacts/agent-system/lint-example.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## stylelint · Stylelint

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 17.16.0；当前CSS/Vue为空 |
| 用途/适用场景 | CSS语法/样式；不能证明设计令牌或页面视觉。 |
| 版本和前置要求 | .stylelintrc.json；D-01保留TOK-01。 |
| 安装方案 | 复用锁定npm依赖；不装第二套样式工具。 |
| 输入参数 | src/**/*.{css,scss,vue}，现有allow-empty-input；记录匹配数。 |
| 输出解析 | 退出码、文件/行/规则；空输入0记EMPTY_INPUT，不记UI通过。 |
| 错误处理 | 按实际规则定位；语法/配置/资源错误分别报告，不使用fix命令作为独立评审。 |
| 替代方案及限制 | 人工令牌检查可补TOK-01但不替代Stylelint；两者覆盖不同。 |
| 许可证及限制 | MIT；配置包与Vue解析依赖各自许可。 |

检查方法：

~~~powershell
Test-Path -LiteralPath node_modules/stylelint/bin/stylelint.mjs
node node_modules/stylelint/bin/stylelint.mjs --version
rg --files src -g "*.css" -g "*.scss" -g "*.vue"
~~~

调用示例（本阶段仅供审阅）：

~~~text
npm run lint:css
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## playwright · Playwright

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 1.65.1 CLI已安装；API request测试可用；浏览器矩阵未验收 |
| 用途/适用场景 | 健康API、端到端、交互和响应式验证；Design/Frontend/AI Test/Acceptance共享。 |
| 版本和前置要求 | quality/playwright/playwright.config.js；页面测试需要真实页面与浏览器。 |
| 安装方案 | 复用npm ci；需要页面测试且获准进入实施时，按已安装CLI帮助安装所需浏览器（如node node_modules/@playwright/test/cli.js install chromium），记录系统依赖和下载。 |
| 输入参数 | E2E_BASE_URL必须loopback授权目标；E2E_HEALTH_PATH当前应固定/actuator/health；真实页面、状态与视口矩阵另提供。 |
| 输出解析 | 发现/执行/跳过/失败数，HTML/JSON及trace/截图；--list不执行，request通过不算UI。 |
| 错误处理 | 403/404/DOWN/坏JSON等应使健康用例失败；8场景版本尚未复跑。先修目标/重定向边界问题再新增自动执行。 |
| 替代方案及限制 | Newman可独立验证HTTP，但不替代页面、键盘或视觉验收。 |
| 许可证及限制 | Apache-2.0；浏览器二进制各自条款。 |

检查方法：

~~~powershell
node node_modules/@playwright/test/cli.js --version
npm run test:e2e -- --list
# 浏览器存在性须在页面验证前核对安装版本帮助，不在规划阶段下载
~~~

调用示例（本阶段仅供审阅）：

~~~text
npm run test:e2e -- --grep AC-HEALTH --retries=0
node quality/agent-system/health-regression.mjs
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## newman · Newman / Postman collection

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 6.2.3；真实本地历史样本3断言通过 |
| 用途/适用场景 | AI Test/Acceptance接口合同及回归；复用现有Postman资产。 |
| 版本和前置要求 | 已存在collection/environment；运行目标显式。 |
| 安装方案 | 复用锁定npm依赖；不要求Postman桌面订阅来跑Newman。 |
| 输入参数 | -e环境文件；--env-var覆盖baseUrl/healthPath；不得含生产URL或真Token字面量。 |
| 输出解析 | run.stats、executions、failures；HTTP200/status=UP/<2000ms分别断言，不能只看请求成功。 |
| 错误处理 | runner的--base-url尚不影响Newman，先修传参一致性；实际目标必须从报告核对；禁止--suppress-exit-code掩盖失败。 |
| 替代方案及限制 | Playwright request可补独立复验；改变断言须审查，不静默换集合。 |
| 许可证及限制 | Newman Apache-2.0；Postman服务与桌面功能条款另核。 |

检查方法：

~~~powershell
node node_modules/newman/bin/newman.js --version
Test-Path -LiteralPath quality/postman/ai-demo-v2.postman_collection.json
Test-Path -LiteralPath quality/postman/local.postman_environment.json
~~~

调用示例（本阶段仅供审阅）：

~~~text
node node_modules/newman/bin/newman.js run quality/postman/ai-demo-v2.postman_collection.json -e quality/postman/local.postman_environment.json --env-var baseUrl=http://127.0.0.1:8080 --env-var healthPath=/actuator/health --reporters cli,json --reporter-json-export .artifacts/agent-system/api-example.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## jmeter · Apache JMeter

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 直接JAVA_HOME/java运行D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar -v已确认5.6.3；旧PATH探测误报MISSING |
| 用途/适用场景 | AI Test的授权环境性能验证；DevOps协作观察资源。 |
| 版本和前置要求 | 复用5.6.3；确认现有JMX与v2接口、负载预算；不新增同类压测工具。 |
| 安装方案 | 现有绝对路径可用，不重复安装；若需迁移，从Apache官方固定版本并验证摘要。 |
| 输入参数 | 目标/端口/持续时间/线程/数据集/预算；现有JMX含v1 /api/admin，不可直接作为v2验收。 |
| 输出解析 | JTL中样本数/错误率/分位数/吞吐及资源曲线；只启动进程或生成空报告无效。 |
| 错误处理 | scripts/run-jmeter.ps1会输出Token参数，未修前禁止传真实Token；工具存在不代表性能基线有效。超预算停止本任务负载并保存证据。 |
| 替代方案及限制 | 固定低负载HTTP样本仅诊断，不替代JMeter性能验收或长期容量结论。 |
| 许可证及限制 | Apache-2.0；插件额外核验，本轮不加插件。 |

检查方法：

~~~powershell
Test-Path -LiteralPath "D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar"
& (Join-Path $env:JAVA_HOME "bin/java.exe") -jar "D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar" -v
~~~

调用示例（本阶段仅供审阅）：

~~~text
Get-Content -LiteralPath scripts/run-jmeter.ps1
Get-Content -LiteralPath quality/jmeter/ai-demo-v2-loadtest.jmx
# 性能阶段：先修v1端点与脚本Token日志，再按脚本真实TargetHost/Port/Duration/Threads参数执行
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## docker · Docker / Compose

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | CLI29.1.3已安装；daemon/Compose及实际运行未在本阶段验收 |
| 用途/适用场景 | DevOps本地镜像构建、运行/部署可复现性；Security复用镜像digest扫描。 |
| 版本和前置要求 | 既有Dockerfile；本仓库当前无Compose，不能运行docker-config后声称通过。 |
| 安装方案 | 优先现有Docker；daemon未启用先明确环境原因；Desktop商业订阅/虚拟化前置由组织核验。 |
| 输入参数 | 上下文根、Dockerfile、固定本地tag；禁止push与生产环境上下文。 |
| 输出解析 | build退出码、镜像ID/digest、运行用户/健康/启动证据；CLI版本不代表daemon就绪。 |
| 错误处理 | 当前root运行/mutable基础tag/无HEALTHCHECK列差距；daemon不可用BLOCKED；不拉生产镜像或删他人容器卷。 |
| 替代方案及限制 | java -jar可验证应用本地行为，不代替镜像加固、Compose和部署验收。 |
| 许可证及限制 | Moby/Docker CLI等组件Apache-2.0；Docker Desktop订阅和基础镜像许可单独核验。 |

检查方法：

~~~powershell
docker --version
docker version
docker compose version
Test-Path -LiteralPath ops/docker/Dockerfile
~~~

调用示例（本阶段仅供审阅）：

~~~text
docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .
# 如未来明确Compose文件：docker compose -f <实际文件> config --quiet
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## prometheus · Prometheus promtool

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | promtool缺失；ops/prometheus配置存在；Actuator/Prometheus历史本地接口可访问 |
| 用途/适用场景 | DevOps检查抓取配置与告警规则；AI Test提供可观测验证输入。 |
| 版本和前置要求 | 未来固定与目标Prometheus兼容的promtool版本，先列规则文件；不猜版本。 |
| 安装方案 | 先查现有Prometheus发行包；缺失才提出官方固定版本/组织镜像方案，审核兼容/摘要，不在本阶段装。 |
| 输入参数 | 现有YAML及rule_files路径；检查只针对配置，不访问生产。 |
| 输出解析 | 退出码/具体YAML或规则错误；上线后还需真实targets/up及告警触发/恢复。 |
| 错误处理 | 未安装BLOCKED；不能只读取配置就报抓取成功；网络断开与指标不存在分开。 |
| 替代方案及限制 | 文本/YAML人工核对只能形成有限审查；Actuator指标响应不替代promtool和真实抓取。 |
| 许可证及限制 | Apache-2.0。 |

检查方法：

~~~powershell
Get-Command promtool -ErrorAction SilentlyContinue
Test-Path -LiteralPath ops/prometheus/prometheus.yml
rg --files ops/prometheus
~~~

调用示例（本阶段仅供审阅）：

~~~text
promtool --version
promtool check config ops/prometheus/prometheus.yml
# 对实际告警规则路径逐一执行promtool check rules <规则文件>
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## gitleaks · Gitleaks

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 未安装，未执行扫描 |
| 用途/适用场景 | Security扫描本次文件或明确Git历史范围的潜在密钥，避免输出明文。 |
| 版本和前置要求 | 未来固定版本并核实其dir/git命令及参数；无项目规则文件。 |
| 安装方案 | 采用官方固定release校验摘要，或组织批准的本地工具包；不自动安装。先使用默认规则试验合成探针，项目定制另审。 |
| 输入参数 | 文件范围/排除产物与依赖/脱敏选项；历史扫描另用版本支持的git子命令并限定revision。 |
| 输出解析 | 脱敏JSON的RuleID/File/StartLine/Fingerprint；核对退出码与发现，报告中不得复制Secret。 |
| 错误处理 | 工具错误≠发现密钥；候选参数未经本机执行验证。误报记录规则、位置、理由和期限，不全局白名单。 |
| 替代方案及限制 | 人工读取与rg搜索为有限审查，不能写“0密钥”或替代门禁。 |
| 许可证及限制 | MIT；规则来源和外传服务需另核。 |

检查方法：

~~~powershell
Get-Command gitleaks -ErrorAction SilentlyContinue
# 可用后：gitleaks version；gitleaks dir --help
~~~

调用示例（本阶段仅供审阅）：

~~~text
# 以下为候选调用，安装后以该版本help核实再注册
gitleaks dir . --redact --report-format json --report-path .artifacts/agent-system/gitleaks-example.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## semgrep · Semgrep

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 未安装，项目本地规则未建立，未扫描 |
| 用途/适用场景 | Security源代码安全模式检查；与代码评审共享发现。 |
| 版本和前置要求 | 未来固定支持目标语言的版本；验证Windows支持，不强行假设pip安装成功。 |
| 安装方案 | 官方兼容运行环境/已有WSL/组织镜像先选一种；新增环境需审批。先审规则来源许可，禁止自动拉不明registry规则。 |
| 输入参数 | 已审本地规则和授权源码范围；--error让发现反映退出状态。 |
| 输出解析 | results/errors、规则/路径/行、语言解析覆盖、忽略/跳过数；扫描无覆盖不记通过。 |
| 错误处理 | 配置缺失/不支持语言/解析失败分别标BLOCKED或覆盖缺口；不要使用// true。 |
| 替代方案及限制 | Code Quality人工数据流检查可并行，不等同静态安全扫描覆盖。 |
| 许可证及限制 | 引擎、规则集、商业服务分别核验；注册表历史标注LGPL-2.1不能代替所选发行版许可审查。 |

检查方法：

~~~powershell
Get-Command semgrep -ErrorAction SilentlyContinue
# 可用后：semgrep --version；semgrep scan --help
~~~

调用示例（本阶段仅供审阅）：

~~~text
# 候选，security/semgrep.yml尚未创建，进入实施后先评审规则
semgrep scan --config security/semgrep.yml --error --json --output .artifacts/agent-system/semgrep-example.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## snyk · Snyk CLI

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 本地未安装/未认证；CI已接线但无Token会跳过 |
| 用途/适用场景 | Security依赖漏洞门禁；不能与Trivy重复设为同一PR门禁。 |
| 版本和前置要求 | 沿用D-02依赖PR/high；CI当前snyk@1浮动，固定版是待审改进。 |
| 安装方案 | 确认组织账户许可与授权后选固定CLI版本；安装范围优先项目/专用目录，不自动全局安装升级。 |
| 输入参数 | POM/package/lock；环境注入SNYK_TOKEN；分析外传与组织设置须核验。 |
| 输出解析 | 区分漏洞（一般exit1）、扫描错误、项目未识别；按实际CLI帮助解释。记录包/路径/CVE/修复版本。 |
| 错误处理 | 无Token/网络/权限BLOCKED；CI跳过不是无漏洞。不能用降低阈值或换工具规避D-02。 |
| 替代方案及限制 | SBOM+人工漏洞核对仅记录有限覆盖；改变正式门禁需统一审查。 |
| 许可证及限制 | CLI与SaaS适用Snyk条款，账户额度和商业使用须组织核验。 |

检查方法：

~~~powershell
Get-Command snyk -ErrorAction SilentlyContinue
# 可用后：snyk --version；snyk test --help
# 仅检查SNYK_TOKEN是否存在，禁止输出值
~~~

调用示例（本阶段仅供审阅）：

~~~text
snyk test --all-projects --severity-threshold=high --json-file-output=.artifacts/agent-system/snyk-example.json
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## trivy · Trivy

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 本地未安装；CI镜像扫描接线存在；本轮未查远程CI成功 |
| 用途/适用场景 | Security/DevOps镜像OS及依赖漏洞检查。 |
| 版本和前置要求 | 沿用D-02 CRITICAL,HIGH + ignore-unfixed；固定CLI/漏洞库及镜像digest。 |
| 安装方案 | 先复用组织工具/已批准CI；本地选官方固定release和验证摘要，核漏洞库网络/离线策略。 |
| 输入参数 | 本地已构建镜像，记录实际digest、OS、包清单与漏洞库时间；禁止自动推镜像。 |
| 输出解析 | Results/Vulnerabilities、严重度、已修复状态；exit1可指门禁发现，执行错误需看stderr和JSON完整性。 |
| 错误处理 | 数据库下载或镜像解析失败BLOCKED，不解释成0漏洞；ignore-unfixed排除项仍披露风险。 |
| 替代方案及限制 | 已生成SBOM可供审查，但不能替代实际目标镜像扫描。 |
| 许可证及限制 | Apache-2.0；漏洞数据源许可另核。 |

检查方法：

~~~powershell
Get-Command trivy -ErrorAction SilentlyContinue
# 可用后：trivy --version；trivy image --help
~~~

调用示例（本阶段仅供审阅）：

~~~text
trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 --format json --output .artifacts/agent-system/trivy-example.json ai-demo-v2:local
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## jira · Atlassian Rovo MCP

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 本会话真实search/createJiraIssue成功，ADV-12存在；权限每会话重核 |
| 用途/适用场景 | Requirements/Main共享任务追踪，记录需求/依赖/未完成，避免重复单据。 |
| 版本和前置要求 | 调用当时工具schema；cloudId=a2a12af0-0e85-4c0d-b937-68897004320a，project=ADV。 |
| 安装方案 | 使用已配置MCP连接；若认证失效按连接器返回指引重连，不自行读取Token。当前旧端点迁移由用户连接设置处理。 |
| 输入参数 | 实际issue key/目标项目/内容；创建前搜索，关系查询用Teamwork Graph；本规划阶段不写外部状态。 |
| 输出解析 | issue id/key/URL/fields及isError；记录真实响应，文本成功≠状态已转换。 |
| 错误处理 | 认证/额度/权限失败保留本地任务记录为待同步；不得建第二项目或口头假称已同步。 |
| 替代方案及限制 | 本地任务包可保持可追踪性；恢复后在同一ADV项目去重同步。 |
| 许可证及限制 | Atlassian服务条款、Rovo额度与账户权限；MCP不授予额外权限。 |

检查方法：

~~~powershell
发现可用Atlassian工具后，用search查精确"ADV-12"或getJiraIssue读取该key；工具可见不等于授权成功。
~~~

调用示例（本阶段仅供审阅）：

~~~text
search({query: '"ADV-12"'})
getJiraIssue({cloudId:"a2a12af0-0e85-4c0d-b937-68897004320a",issueIdOrKey:"ADV-12"})
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## notion · Notion MCP

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 本会话fetch读取成功；本轮未写同步 |
| 用途/适用场景 | Documentation/Main共享项目背景、决策与文档导航；保留唯一项目中心。 |
| 版本和前置要求 | 官方项目页和07体系；内容写前读取Notion Markdown规范和目标原文。 |
| 安装方案 | 使用既有连接；不装第二个文档平台；认证失效用户在连接设置处理。 |
| 输入参数 | 真实page id、已取原文、最小diff；计划正文以本地版本路径/摘要与Notion导航关联。 |
| 输出解析 | 实际page URL、warnings、变更结果；异步任务必须等到succeeded。 |
| 错误处理 | 权限/配额/冲突阻塞同步，保留本地文件和待同步列表，不覆盖未知子页面。 |
| 替代方案及限制 | 本地docs供用户审阅；不额外创建第二项目或私有副本冒充官方。 |
| 许可证及限制 | Notion工作区条款和账户访问；文件/外传权限独立核验。 |

检查方法：

~~~powershell
notion_fetch({id:"41ec164a7ba08186a669c38fd349bf3e"})
# 检查truncated/unknown_block_count，不能忽略被省略的内容
~~~

调用示例（本阶段仅供审阅）：

~~~text
notion_fetch({id:"41ec164a7ba08186a669c38fd349bf3e"})
# 授权同步阶段按fetch的唯一old_str执行notion_update_page(command="update_content")
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## figma · Figma MCP

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | 工具schema可见；本轮未验证官方文件访问/编辑，不记已就绪 |
| 用途/适用场景 | Design写官方设计；Frontend/Acceptance读取节点/令牌/截图对照。 |
| 版本和前置要求 | 官方fileKey=HMQcM06vmEIs2vjctF2Hjo；先create_session；按动作加载对应Skill。 |
| 安装方案 | 复用现有MCP和插件Skills；文件权限错误时whoami诊断；本阶段不写设计/创建文件。 |
| 输入参数 | 实际fileKey/nodeId/sessionId；明确读/写范围，Figma节点写权不由本地目录自动授予。 |
| 输出解析 | 节点/变量/组件引用/截图/工具错误；截图不是可编辑节点交付。 |
| 错误处理 | 未授权/额度不足/节点失效BLOCKED，保留本地规格；不静默新建文件或生成图替代唯一设计源。 |
| 替代方案及限制 | 本地设计规格可作为待审输入；不能据此通过Figma一致性验收。 |
| 许可证及限制 | Figma服务条款与座席/AI额度，付费生成按工具要求确认；本轮不调用付费生成。 |

检查方法：

~~~powershell
create_session({fileKey:"HMQcM06vmEIs2vjctF2Hjo",description:"当前任务"})；后续均用返回sessionId；无nodeId先get_metadata列页面。
~~~

调用示例（本阶段仅供审阅）：

~~~text
search_design_system({fileKey:"HMQcM06vmEIs2vjctF2Hjo",sessionId:"返回的UUID",queries:[{entity:"component",query:"已确认需求的组件名"}]})
# get_design_context与use_figma分别先加载对应Skill；nodeId使用实际读取结果
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## agent-system · 仓库治理脚本

| 项目 | 明确方案 |
| --- | --- |
| 当前状态/版本 | Python脚本和注册表存在；旧80/104项验证过期；21个历史单测曾通过 |
| 用途/适用场景 | 共享任务包检查、目录冲突、固定argv运行、工具状态和证据汇总。 |
| 版本和前置要求 | 先适配12角色/17领域/59项范围，再重新验证；现实现不具备全规则强制能力。 |
| 安装方案 | 仓库代码无需额外安装；依赖Python标准库；新功能/安全缺陷按下一阶段最小补丁和测试修复。 |
| 输入参数 | 真实任务JSON、角色写域、规范版本、Workflow/命令ID；禁shell串接。 |
| 输出解析 | status/errors、命令manifest、输入hash、stdout/stderr；run_status≠task_status，验收者独立判定。 |
| 错误处理 | 未知字段/非对象/路径/目标边界未完全防御；输入hash覆盖不足、Newman目标不一致；修前不能扩展执行范围。 |
| 替代方案及限制 | 人工读取文件和原始命令结果可有限复核；不声称替代机器权限守卫。 |
| 许可证及限制 | 仓库内部脚本许可证以项目LICENSE为准；未确认对外发布许可。 |

检查方法：

~~~powershell
Test-Path -LiteralPath .agents/tools/task_packet.py
Test-Path -LiteralPath .agents/tools/run_task.py
Test-Path -LiteralPath agents/tools/registry.json
py -3 --version
~~~

调用示例（本阶段仅供审阅）：

~~~text
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json agents/tasks/ADV-12-GATES.json --parallel
# 修复并获准进入实施验证后：py -3 .agents/tools/run_task.py agents/tasks/ADV-12-HEALTH.json --commands health-regression
~~~

证据：工具探测、实际argv/参数（脱敏）、时间/耗时、cwd、输入摘要、退出码和原始报告一并登记；没有运行就填NOT_RUN，不填0问题。

## SonarQube · 复用现有平台能力

已存在scripts/sonar-scan.ps1与sonar-project.properties。当前脚本先Maven verify，再用Scanner CLI或Maven sonar:sonar上传；SONAR_TOKEN仅环境注入。脚本输出“扫描完成”没有等待后台计算与Quality Gate结果，故目前不能闭环验收。服务版本/Scanner版本/认证本阶段均未核验，不追加许可证或服务就绪结论。

检查Get-Command sonar-scanner、实际ScannerHome/bin/sonar-scanner.bat及其版本、服务API和账户访问；缺失时复用脚本Maven回退但先固定插件版本、核兼容及许可。SonarQube版本/Edition决定授权条款，Scanner与服务分别核验。离线Code Review不是Sonar替代门禁。

~~~powershell
Get-Content -LiteralPath scripts/sonar-scan.ps1
# 仅在服务/Token就绪并进入验证阶段
powershell -File scripts/sonar-scan.ps1 -SonarHostUrl http://localhost:9000 -ProjectKey ai-demo-v2
~~~

下一阶段修正：传入sonar.qualitygate.wait=true及有限timeout（先核安装版本），或依据report-task.txt的ceTaskId轮询计算任务，成功后读取对应analysisId的qualitygates/project_status。记录提交摘要、计算状态、门禁状态和失败条件；超时/权限错误BLOCKED；不以HTTP200或Scanner退出0代表Gate通过。误报须附规则ID、最小复现、影响面、到期日及统一审核记录。

## 注册整合与失败分类

工具使用规则已整合到agents/tools/registry.json与agents/tools/MANUAL.md；版本/安装观察仍须使用时按需核实，不因设计批准声称安装成功。MISSING（无程序）、BROKEN（无法执行）、BLOCKED（凭据/目标/数据等前提缺失）、FAIL（检查实际发现）、NOT_APPLICABLE（范围确不相关）、NOT_RUN（未执行）分开报告。替代改变验收覆盖时先给差异与提案，不自行宣称等价。



## Sonar 本次分析与最终门禁的精确关联

此段是待实施流程，不代表现脚本已支持或本轮已扫描。先核实际服务/Scanner 版本和 API 权限，再选择其支持的等待方式。

1. 分析前记录本次 run/task、项目 key、分支（如版本支持）、工作树 SHA256 清单与 coverage XML 摘要。确认没有其他写者并发改变扫描输入。
2. 上传后定位该次 Scanner 生成的 report-task.txt（以日志返回路径为准，不猜固定目录），读取 ceTaskId；不记录 Token。文件缺失或任务 ID 无法与本次运行对应则 NEEDS_REVIEW。
3. 用该 ceTaskId 查询该服务的计算任务；PENDING/IN_PROGRESS 有限轮询，默认候选总期限 300 秒、间隔 5 秒，采用可中断等待并保持进度可见。期限是技术候选，实施时按实际版本及服务容量确认。
4. SUCCESS 后取返回的 analysisId，按 analysisId 查询 Quality Gate。不得只按项目 key 获取可能属于他人/旧版本的最新结果。记录本次任务 ID、analysisId、Gate status、conditions、查询时间及脱敏原始响应。
5. Gate OK 且输入摘要仍一致，才给该门禁 PASS；Gate ERROR/条件失败为 FAIL；计算 FAILED/CANCELED 为执行失败；超时/认证失败/拿不到对应分析为 BLOCKED，任务保持 NEEDS_REVIEW。不得继承别次分析的通过状态。
6. 实际版本支持 sonar.qualitygate.wait 时也须保留本次任务关联与最终日志；不能仅凭 Scanner 退出 0 判断业务通过。扫描后源码、配置或覆盖输入变化，相关结论过期。

候选 API 调用以实际 Sonar 版本帮助为准：GET /api/ce/task?id=<本次ceTaskId>；GET /api/qualitygates/project_status?analysisId=<返回analysisId>。凭据从环境或受控通道注入，不把密钥拼进可输出命令行。当前没有核实服务可用、响应结构、Scanner 许可或最终 Gate，因此上述仍待真实验证。

## 运行产物和副作用目录

任务包配套 ownership/context 必须给 role、源码/文档 write、artifact_write、cache_write、external_effects 与唯一写者。报告默认 .artifacts/agent-system/<task>/<run>/<role>/；Maven 的 target 在根目录共享，需单写者串行，执行前后记录报告摘要。已配置的 Maven/npm/浏览器缓存可按已授权检查使用；安装/下载/覆盖缓存须先说明真实需要与许可，不从报告写权推定。

Code Quality 可以获准写 target 和自身原始报告，仍保持源码只读。ESLint/Stylelint 选择无 --fix 命令；npm ci、生成代码、格式化、镜像构建或分析上传都要单列副作用，不默认为只读检查。本轮设计生效不执行上述业务命令。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。


