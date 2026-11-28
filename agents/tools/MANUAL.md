# 共享工具使用手册

状态 APPROVED；本批批准见 [批准记录](../../docs/agents/approvals/ADV-12-approved.json)。下列23项复用已有工具与脚本（ADV-127 新增 security-gates 与 gitnexus）；批准代表使用规则生效，不代表已安装、认证或运行成功。历史观察只作定位，真正任务仅探测需要的工具，不全量启动构建、扫描、服务或浏览器。

原始日志、退出码、时间、目标与输入SHA256写 .artifacts/agent-system/<task>/<run>/<role>/。工具缺失记MISSING；程序不能运行记BROKEN；必需认证/服务/输入缺失记BLOCKED；检查实际不符合记FAIL；无运行记NOT_RUN。替代有覆盖差异时记录差异与审批依据。

## repository · Git / ripgrep

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| 适用角色 | product_manager、solution_architect、ui_ux_designer、java_developer、vue_developer、code_reviewer、ai_test_engineer、security_engineer、devops_engineer、tech_writer、main_orchestrator、acceptance |
| 版本要求 | 复用已安装版本，历史读取支持所用参数；不自动升级。 |
| 历史观察 | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查） |
| 安装与前提 | 缺失时从组织已批准的 Git for Windows / ripgrep 官方发行包选择固定版本，校验来源与摘要后放入批准的工具目录；本阶段不安装。 |
| 调用前置 | 仓库读权限；Git写另需明确用户授权及机器策略允许；本次主控本地add/commit已获授权 |
| 输入与参数 | 仓库根为cwd；rg路径和模式；git diff只读取已有变更，不含凭据文件。 |
| 输出与解析 | Git退出0表示命令执行；rg退出0有匹配、1无匹配、2执行错误。无匹配是待分析信息。 |
| 错误处理 | 路径错误/非仓库先核对cwd；大输出缩小范围。不能用git reset/checkout清理他人改动。 |
| 替代与限制 | 已授权的本地文件API可读相同文件；不能替代历史diff审查。 |
| 许可与使用限制 | Git GPL-2.0；ripgrep MIT/Unlicense；核对所用发行包。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command git,rg -ErrorAction SilentlyContinue
git --version
rg --version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
git status --short
git diff --stat
rg -n "health|actuator" src quality
rg --files docs/standards
~~~

## python · Python

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 任务包、命令运行器、资产校验和单元测试的运行时。 |
| 适用角色 |  |
| 版本要求 | 现有治理脚本要求Python >=3.11；使用已核实解释器。 |
| 历史观察 | 3.13.1；Windows py -3 可用 |
| 安装与前提 | 优先现有解释器；若缺失，使用组织批准的Python 3.11+发行包，先核架构与py启动器；不为治理安装第三方包。 |
| 调用前置 | Python >=3.11，Windows 使用 py -3 |
| 输入与参数 | UTF-8 JSON任务包，仓库路径；标准库脚本不接受任意shell文本。 |
| 输出与解析 | 退出码+JSON status/errors；类型异常不得被误认为业务失败。 |
| 错误处理 | py不存在可用已确认python.exe替代并记录路径；不能把版本探测当脚本通过。 |
| 替代与限制 | Windows python.exe须验证sys.version和所用路径；不能用其他语言重写后假称同一验证。 |
| 许可与使用限制 | PSF-2.0；第三方包各自许可。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command py -ErrorAction SilentlyContinue
py -3 --version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
~~~

## maven · Apache Maven

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 编译、单元测试、JaCoCo、CycloneDX SBOM和可执行jar；适用Backend/AI Test/Code Quality/DevOps/Architecture。 |
| 适用角色 | solution_architect、java_developer、code_reviewer、ai_test_engineer、security_engineer、devops_engineer |
| 版本要求 | 以pom的JDK25和插件要求为准；.mvn/settings-v2.xml；不改依赖版本。 |
| 历史观察 | 3.9.9，mvn -v 实际Java25.0.1 |
| 安装与前提 | 复用Maven3.9.9；缺失时固定Apache官方3.9系列兼容版，校验包；下载/缓存和镜像问题单独处理，不静默升级插件。 |
| 调用前置 | JDK 25；仓库 .mvn/settings-v2.xml；缓存/网络可用 |
| 输入与参数 | 根POM、settings、本任务源码/资源/测试；-DskipTests只能证明编译。 |
| 输出与解析 | 检查退出码、Surefire发现数/失败数、JaCoCo XML、SBOM。当前仅1个单测；Failsafe/ArchUnit未真正接线。 |
| 错误处理 | 依赖解析失败标环境；编译/断言失败交源文件写者；不得跳测试、降1%门槛替代verify。 |
| 替代与限制 | 无wrapper时不虚构mvnw；IDE构建仅作诊断，不能替代相同Maven门禁。 |
| 许可与使用限制 | Apache-2.0；生成SBOM还须包含依赖许可证事实。 |

安装/可用性检查（按需运行）：

~~~text
mvn -v
Test-Path -LiteralPath .mvn/settings-v2.xml
Test-Path -LiteralPath pom.xml
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
mvn -s .mvn/settings-v2.xml -q -DskipTests compile
mvn -s .mvn/settings-v2.xml -q verify
~~~

## java-runtime · JDK / java

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 启动本地真实jar、JMeter和诊断运行时。 |
| 适用角色 | java_developer、devops_engineer |
| 版本要求 | POM目标25；本地显式解析JAVA_HOME/bin/java.exe，不能降到21/17。 |
| 历史观察 | JAVA_HOME的Oracle Java25.0.1可用；PATH java损坏（旧jre7/jvm.cfg） |
| 安装与前提 | 先修正当前进程的工具路径，不擅自改系统PATH；若需发行版变更，提交兼容性与许可方案后由用户决定。 |
| 调用前置 | 检查 JAVA_HOME 的 java，不依赖损坏的 PATH java |
| 输入与参数 | 明确绝对java路径、已构建jar、loopback端口、禁业务外联配置。 |
| 输出与解析 | 版本stderr+退出码、启动日志、健康与指标；进程存在不代表ready。 |
| 错误处理 | PATH故障不判应用失败；使用已验证JAVA_HOME仍失败则保留日志。关闭仅本任务启动的进程。 |
| 替代与限制 | 兼容JDK25须先核许可与项目约束；不把JRE21降级当修复。 |
| 许可与使用限制 | 本机是Oracle Java(TM)，不能直接写成OpenJDK GPL许可；发行版使用条款待组织核验。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin/java.exe")
& (Join-Path $env:JAVA_HOME "bin/java.exe") -version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
& (Join-Path $env:JAVA_HOME "bin/java.exe") -version
# jar启动仅在本地验证阶段使用已确认的完整文件名和配置；见端到端计划
~~~

## npm · Node.js / npm

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 复用项目锁定的质量工具和npm scripts；不另装全局同类工具。 |
| 适用角色 | vue_developer |
| 版本要求 | 按package-lock与当前Node22运行；没有Vue build/typecheck脚本。 |
| 历史观察 | Node22.14.0；npm10.9.2 |
| 安装与前提 | node_modules缺失且进入实施阶段后才使用npm ci；脚本执行/网络权限依任务约束。新增包先核必要性、版本、许可和审批。 |
| 调用前置 | 先检查 package.json/node_modules；本轮不安装依赖 |
| 输入与参数 | 仓库package/lock、现有scripts；不要猜npm run build/test/typecheck。 |
| 输出与解析 | 脚本退出码与底层报告；列出脚本只证明存在。 |
| 错误处理 | lock不同步先报告，不用npm install重写lock绕过；Node不兼容先核要求。 |
| 替代与限制 | 可直接node执行已安装CLI；记录argv相同与输出差异。 |
| 许可与使用限制 | Node多许可（含MIT）；npm Artistic-2.0，依实际发行包核验。 |

安装/可用性检查（按需运行）：

~~~text
node --version
npm --version
Get-Content -LiteralPath package.json
Test-Path -LiteralPath package-lock.json
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
npm run
npm run lint:js
npm run lint:css
npm run test:e2e -- --list
~~~

## eslint · ESLint

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | JS/Vue规则检查；Code Quality/Frontend共享。 |
| 适用角色 | vue_developer、code_reviewer |
| 版本要求 | 复用eslint.config.js和已锁版本；不用--fix修改评审对象。 |
| 历史观察 | 10.15.0已安装；全量lint历史结果FAIL（Hook内4处） |
| 安装与前提 | 复用npm ci锁定安装；不新增第二套lint。 |
| 调用前置 | 现有 eslint.config.js，不能 --fix 隐式改实现 |
| 输入与参数 | 当前配置和扫描文件；警告阈值0；基线与新增分开记。 |
| 输出与解析 | JSON filePath/messages/ruleId/line/severity；退出0无违规、1违规、2配置/内部问题（以安装版本帮助为准）。 |
| 错误处理 | 受保护Hook违规保留失败并最小修正；自保护拒绝时由用户应用明确补丁，不能ignore全文件或关规则刷绿。本次Hook已由Bean应用并通过限定ESLint。 |
| 替代与限制 | 局部扫描可帮助定位；不能替代全量门禁。 |
| 许可与使用限制 | MIT；插件另核。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath node_modules/eslint/bin/eslint.js
node node_modules/eslint/bin/eslint.js --version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
npm run lint:js
# 需要JSON报告时，先建立本任务产物目录
node node_modules/eslint/bin/eslint.js . --max-warnings 0 --format json --output-file .artifacts/agent-system/lint-example.json
~~~

## stylelint · Stylelint

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | CSS语法/样式；不能证明设计令牌或页面视觉。 |
| 适用角色 | vue_developer、code_reviewer |
| 版本要求 | .stylelintrc.json；D-01保留TOK-01。 |
| 历史观察 | 17.16.0；当前CSS/Vue为空 |
| 安装与前提 | 复用锁定npm依赖；不装第二套样式工具。 |
| 调用前置 | 空仓库成功不代表 UI 通过；不代替 TOK-01 |
| 输入与参数 | src/**/*.{css,scss,vue}，现有allow-empty-input；记录匹配数。 |
| 输出与解析 | 退出码、文件/行/规则；空输入0记EMPTY_INPUT，不记UI通过。 |
| 错误处理 | 按实际规则定位；语法/配置/资源错误分别报告，不使用fix命令作为独立评审。 |
| 替代与限制 | 人工令牌检查可补TOK-01但不替代Stylelint；两者覆盖不同。 |
| 许可与使用限制 | MIT；配置包与Vue解析依赖各自许可。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath node_modules/stylelint/bin/stylelint.mjs
node node_modules/stylelint/bin/stylelint.mjs --version
rg --files src -g "*.css" -g "*.scss" -g "*.vue"
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
npm run lint:css
~~~

## playwright · Playwright

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 健康API、端到端、交互和响应式验证；Design/Frontend/AI Test/Acceptance共享。 |
| 适用角色 | ui_ux_designer、vue_developer、ai_test_engineer、acceptance |
| 版本要求 | quality/playwright/playwright.config.js；页面测试需要真实页面与浏览器。 |
| 历史观察 | 1.65.1 CLI已安装；API request测试可用；浏览器矩阵未验收 |
| 安装与前提 | 复用npm ci；需要页面测试且获准进入实施时，按已安装CLI帮助安装所需浏览器（如node node_modules/@playwright/test/cli.js install chromium），记录系统依赖和下载。 |
| 调用前置 | HTTP request 测试无需浏览器；页面测试需浏览器与真实页面 |
| 输入与参数 | E2E_BASE_URL必须loopback授权目标；E2E_HEALTH_PATH当前应固定/actuator/health；真实页面、状态与视口矩阵另提供。 |
| 输出与解析 | 发现/执行/跳过/失败数，HTML/JSON及trace/截图；--list不执行，request通过不算UI。 |
| 错误处理 | 403/404/DOWN/坏JSON等应使健康用例失败；8场景版本尚未复跑。先修目标/重定向边界问题再新增自动执行。 |
| 替代与限制 | Newman可独立验证HTTP，但不替代页面、键盘或视觉验收。 |
| 许可与使用限制 | Apache-2.0；浏览器二进制各自条款。 |

安装/可用性检查（按需运行）：

~~~text
node node_modules/@playwright/test/cli.js --version
npm run test:e2e -- --list
# 浏览器存在性须在页面验证前核对安装版本帮助，不在规划阶段下载
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
npm run test:e2e -- --grep AC-HEALTH --retries=0
node quality/agent-system/health-regression.mjs
~~~

## newman · Newman / Postman collection

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | AI Test/Acceptance接口合同及回归；复用现有Postman资产。 |
| 适用角色 | ai_test_engineer、acceptance |
| 版本要求 | 已存在collection/environment；运行目标显式。 |
| 历史观察 | 6.2.3；真实本地历史样本3断言通过 |
| 安装与前提 | 复用锁定npm依赖；不要求Postman桌面订阅来跑Newman。 |
| 调用前置 | 集合及环境存在，目标必须明确 |
| 输入与参数 | -e环境文件；--env-var覆盖baseUrl/healthPath；不得含生产URL或真Token字面量。 |
| 输出与解析 | run.stats、executions、failures；HTTP200/status=UP/<2000ms分别断言，不能只看请求成功。 |
| 错误处理 | runner的--base-url尚不影响Newman，先修传参一致性；实际目标必须从报告核对；禁止--suppress-exit-code掩盖失败。 |
| 替代与限制 | Playwright request可补独立复验；改变断言须审查，不静默换集合。 |
| 许可与使用限制 | Newman Apache-2.0；Postman服务与桌面功能条款另核。 |

安装/可用性检查（按需运行）：

~~~text
node node_modules/newman/bin/newman.js --version
Test-Path -LiteralPath quality/postman/ai-demo-v2.postman_collection.json
Test-Path -LiteralPath quality/postman/local.postman_environment.json
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
node node_modules/newman/bin/newman.js run quality/postman/ai-demo-v2.postman_collection.json -e quality/postman/local.postman_environment.json --env-var baseUrl=http://127.0.0.1:8080 --env-var healthPath=/actuator/health --reporters cli,json --reporter-json-export .artifacts/agent-system/api-example.json
~~~

## jmeter · Apache JMeter

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | AI Test的授权环境性能验证；DevOps协作观察资源。 |
| 适用角色 | ai_test_engineer |
| 版本要求 | 复用5.6.3；确认现有JMX与v2接口、负载预算；不新增同类压测工具。 |
| 历史观察 | 直接JAVA_HOME/java运行D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar -v已确认5.6.3；旧PATH探测误报MISSING |
| 安装与前提 | 现有绝对路径可用，不重复安装；若需迁移，从Apache官方固定版本并验证摘要。 |
| 调用前置 | JDK 与 JMX，范围、线程和耗时预算已确定 |
| 输入与参数 | 目标/端口/持续时间/线程/数据集/预算；现有JMX含v1 /api/admin，不可直接作为v2验收。 |
| 输出与解析 | JTL中样本数/错误率/分位数/吞吐及资源曲线；只启动进程或生成空报告无效。 |
| 错误处理 | scripts/run-jmeter.ps1会输出Token参数，未修前禁止传真实Token；工具存在不代表性能基线有效。超预算停止本任务负载并保存证据。 |
| 替代与限制 | 固定低负载HTTP样本仅诊断，不替代JMeter性能验收或长期容量结论。 |
| 许可与使用限制 | Apache-2.0；插件额外核验，本轮不加插件。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath "D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar"
& (Join-Path $env:JAVA_HOME "bin/java.exe") -jar "D:/data/tools/apache-jmeter-5.6.3/bin/ApacheJMeter.jar" -v
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
Get-Content -LiteralPath scripts/run-jmeter.ps1
Get-Content -LiteralPath quality/jmeter/ai-demo-v2-loadtest.jmx
# 性能阶段：先修v1端点与脚本Token日志，再按脚本真实TargetHost/Port/Duration/Threads参数执行
~~~

## docker · Docker / Compose

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | DevOps本地镜像构建、运行/部署可复现性；Security复用镜像digest扫描。 |
| 适用角色 | devops_engineer |
| 版本要求 | 既有Dockerfile；本仓库当前无Compose，不能运行docker-config后声称通过。 |
| 历史观察 | CLI29.1.3已安装；daemon/Compose及实际运行未在本阶段验收 |
| 安装与前提 | 优先现有Docker；daemon未启用先明确环境原因；Desktop商业订阅/虚拟化前置由组织核验。 |
| 调用前置 | CLI 安装不等于 daemon 可用；禁止镜像 push 和生产变更 |
| 输入与参数 | 上下文根、Dockerfile、固定本地tag；禁止push与生产环境上下文。 |
| 输出与解析 | build退出码、镜像ID/digest、运行用户/健康/启动证据；CLI版本不代表daemon就绪。 |
| 错误处理 | 当前root运行/mutable基础tag/无HEALTHCHECK列差距；daemon不可用BLOCKED；不拉生产镜像或删他人容器卷。 |
| 替代与限制 | java -jar可验证应用本地行为，不代替镜像加固、Compose和部署验收。 |
| 许可与使用限制 | Moby/Docker CLI等组件Apache-2.0；Docker Desktop订阅和基础镜像许可单独核验。 |

安装/可用性检查（按需运行）：

~~~text
docker --version
docker version
docker compose version
Test-Path -LiteralPath ops/docker/Dockerfile
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .
# 如未来明确Compose文件：docker compose -f <实际文件> config --quiet
~~~

## prometheus · Prometheus promtool

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | DevOps检查抓取配置与告警规则；AI Test提供可观测验证输入。 |
| 适用角色 | devops_engineer |
| 版本要求 | 未来固定与目标Prometheus兼容的promtool版本，先列规则文件；不猜版本。 |
| 历史观察 | promtool缺失；ops/prometheus配置存在；Actuator/Prometheus历史本地接口可访问 |
| 安装与前提 | 先查现有Prometheus发行包；缺失才提出官方固定版本/组织镜像方案，审核兼容/摘要，不在本阶段装。 |
| 调用前置 | promtool 与规则存在；配置校验不等于实际抓取 |
| 输入与参数 | 现有YAML及rule_files路径；检查只针对配置，不访问生产。 |
| 输出与解析 | 退出码/具体YAML或规则错误；上线后还需真实targets/up及告警触发/恢复。 |
| 错误处理 | 未安装BLOCKED；不能只读取配置就报抓取成功；网络断开与指标不存在分开。 |
| 替代与限制 | 文本/YAML人工核对只能形成有限审查；Actuator指标响应不替代promtool和真实抓取。 |
| 许可与使用限制 | Apache-2.0。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command promtool -ErrorAction SilentlyContinue
Test-Path -LiteralPath ops/prometheus/prometheus.yml
rg --files ops/prometheus
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
promtool --version
promtool check config ops/prometheus/prometheus.yml
# 对实际告警规则路径逐一执行promtool check rules <规则文件>
~~~

## gitleaks · Gitleaks

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | Security扫描本次文件或明确Git历史范围的潜在密钥，避免输出明文。 |
| 适用角色 | security_engineer |
| 版本要求 | 未来固定版本并核实其dir/git命令及参数；无项目规则文件。 |
| 历史观察 | 未安装，未执行扫描 |
| 安装与前提 | 采用官方固定release校验摘要，或组织批准的本地工具包；不自动安装。先使用默认规则试验合成探针，项目定制另审。 |
| 调用前置 | 规则和历史范围明确；证据必须脱敏 |
| 输入与参数 | 文件范围/排除产物与依赖/脱敏选项；历史扫描另用版本支持的git子命令并限定revision。 |
| 输出与解析 | 脱敏JSON的RuleID/File/StartLine/Fingerprint；核对退出码与发现，报告中不得复制Secret。 |
| 错误处理 | 工具错误≠发现密钥；候选参数未经本机执行验证。误报记录规则、位置、理由和期限，不全局白名单。 |
| 替代与限制 | 人工读取与rg搜索为有限审查，不能写“0密钥”或替代门禁。 |
| 许可与使用限制 | MIT；规则来源和外传服务需另核。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command gitleaks -ErrorAction SilentlyContinue
# 可用后：gitleaks version；gitleaks dir --help
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
# 以下为候选调用，安装后以该版本help核实再注册
gitleaks dir . --redact --report-format json --report-path .artifacts/agent-system/gitleaks-example.json
~~~

## semgrep · Semgrep

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | Security源代码安全模式检查；与代码评审共享发现。 |
| 适用角色 | security_engineer |
| 版本要求 | 未来固定支持目标语言的版本；验证Windows支持，不强行假设pip安装成功。 |
| 历史观察 | CLI 未安装；quality/security/semgrep.yml（8条规则）与空基线已就位（ADV-127），CLI 可用后 --update-baseline 激活 |
| 安装与前提 | 官方兼容运行环境/已有WSL/组织镜像先选一种；新增环境需审批。规则源=quality/security/semgrep.yml（仓库自审，不自动拉 registry 规则）。 |
| 调用前置 | 规则与基线在 quality/security/（ADV-127 已建立）；不自动下载并执行不明规则 |
| 输入与参数 | quality/security/semgrep.yml 和授权源码范围；--error 让发现反映退出状态；结果过 semgrep_gate.py 对比基线。 |
| 输出与解析 | results/errors、规则/路径/行、语言解析覆盖、忽略/跳过数；扫描无覆盖不记通过。 |
| 错误处理 | 配置缺失/不支持语言/解析失败分别标BLOCKED或覆盖缺口；不要使用\|\| true。 |
| 替代与限制 | Code Quality人工数据流检查可并行，不等同静态安全扫描覆盖。 |
| 许可与使用限制 | 引擎、规则集、商业服务分别核验；注册表历史标注LGPL-2.1不能代替所选发行版许可审查。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command semgrep -ErrorAction SilentlyContinue
# 可用后：semgrep --version；semgrep scan --help
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
# 规则与基线已就位（ADV-127）：quality/security/semgrep.yml；CLI 未装时改用 security-gates 的 GW-SEC 门禁
semgrep scan --config quality/security/semgrep.yml --metrics=off --json --output .artifacts/agent-system/semgrep-report.json
py -3 quality/security/semgrep_gate.py --report .artifacts/agent-system/semgrep-report.json
~~~

## snyk · Snyk CLI

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | Security依赖漏洞门禁；不能与Trivy重复设为同一PR门禁。 |
| 适用角色 | security_engineer |
| 版本要求 | 沿用D-02依赖PR/high；CI当前snyk@1浮动，固定版是待审改进。 |
| 历史观察 | 本地未安装/未认证；CI已接线但无Token会跳过 |
| 安装与前提 | 确认组织账户许可与授权后选固定CLI版本；安装范围优先项目/专用目录，不自动全局安装升级。 |
| 调用前置 | SNYK_TOKEN 仅环境注入；遵循 D-02 high |
| 输入与参数 | POM/package/lock；环境注入SNYK_TOKEN；分析外传与组织设置须核验。 |
| 输出与解析 | 区分漏洞（一般exit1）、扫描错误、项目未识别；按实际CLI帮助解释。记录包/路径/CVE/修复版本。 |
| 错误处理 | 无Token/网络/权限BLOCKED；CI跳过不是无漏洞。不能用降低阈值或换工具规避D-02。 |
| 替代与限制 | SBOM+人工漏洞核对仅记录有限覆盖；改变正式门禁需统一审查。 |
| 许可与使用限制 | CLI与SaaS适用Snyk条款，账户额度和商业使用须组织核验。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command snyk -ErrorAction SilentlyContinue
# 可用后：snyk --version；snyk test --help
# 仅检查SNYK_TOKEN是否存在，禁止输出值
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
snyk test --all-projects --severity-threshold=high --json-file-output=.artifacts/agent-system/snyk-example.json
~~~

## trivy · Trivy

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | Security/DevOps镜像OS及依赖漏洞检查。 |
| 适用角色 | security_engineer |
| 版本要求 | 沿用D-02 CRITICAL,HIGH + ignore-unfixed；固定CLI/漏洞库及镜像digest。 |
| 历史观察 | 本地未安装；CI镜像扫描接线存在；本轮未查远程CI成功 |
| 安装与前提 | 先复用组织工具/已批准CI；本地选官方固定release和验证摘要，核漏洞库网络/离线策略。 |
| 调用前置 | Docker 镜像与漏洞库可用；CRITICAL,HIGH ignore-unfixed |
| 输入与参数 | 本地已构建镜像，记录实际digest、OS、包清单与漏洞库时间；禁止自动推镜像。 |
| 输出与解析 | Results/Vulnerabilities、严重度、已修复状态；exit1可指门禁发现，执行错误需看stderr和JSON完整性。 |
| 错误处理 | 数据库下载或镜像解析失败BLOCKED，不解释成0漏洞；ignore-unfixed排除项仍披露风险。 |
| 替代与限制 | 已生成SBOM可供审查，但不能替代实际目标镜像扫描。 |
| 许可与使用限制 | Apache-2.0；漏洞数据源许可另核。 |

安装/可用性检查（按需运行）：

~~~text
Get-Command trivy -ErrorAction SilentlyContinue
# 可用后：trivy --version；trivy image --help
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 --format json --output .artifacts/agent-system/trivy-example.json ai-demo-v2:local
~~~

## ones · Jira MCP (mcp-atlassian)

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | ADV全员任务追踪与Wiki导航：13个执行单元与主控一律Jira / Notion-first，开工前建/挂大型工作与具体任務，状态与受托人规则见SPEC-TASK-MANAGEMENT-10。 |
| 适用角色 | 13个执行单元全部（全员共享工具）：product_manager、solution_architect、ui_ux_designer、java_developer、vue_developer、code_reviewer、ai_test_engineer、security_engineer、devops_engineer、tech_writer、main_orchestrator、acceptance、data_engineer |
| 版本要求 | 调用当时工具schema；project=ADV，标识=ADV，team_uuid=ZsznQusn，Wiki pageId=41ec164a-7ba0-81eb-b830-f120b2292ea5。 |
| 历史观察 | 2026-11-22 Jira / Notion迁移实测create/JQL/workflow流转成功（ADV-1~14）；权限每会话重核 |
| 安装与前提 | 使用已配置Jira MCP (mcp-atlassian)连接；认证失效按连接器指引重连，不自行读取Token。 |
| 调用前置 | 当前会话已授权连接器；先JQL查重再建单 |
| 输入与参数 | 实际issue key/目标projectID/内容；issueTypeID用JDpRTSpJ（大型工作）/FHBxTbRR（任务）/WQ4M52L8（需求）/AAHyEVgz（缺陷）/3orE8juZ（子任务）；parentID传父工作项uuid（单元大型工作）；assignee传用户uuid（默认3st1jtGm）；field002描述、field014父工作项。 |
| 输出与解析 | jira_create_issue返回displayID/humanReadableKey/id/url；查询返回uuid/field903/类型/状态；记录真实响应，文本成功≠状态已转换。 |
| 错误处理 | 认证/权限/额度失败保留本地任务记录为待同步；jira_create_issue返回缺uuid时用JQL回查field903；不得建第二项目或口头假称已同步。 |
| 替代与限制 | 本地任务包可保持可追踪性；恢复后在同一ADV项目去重同步。 |
| 许可与使用限制 | Jira / Notion服务条款与账户权限；MCP不授予额外权限。 |

安装/可用性检查（按需运行）：

~~~text
jira_get_user_profile({}) 返回 BeanChan/3st1jtGm 即连通；工具可见不等于授权成功，建单前先用JQL查重。
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
jira_create_issue({projectID:"ADV",issueTypeID:"FHBxTbRR",title:"…",assignee:"3st1jtGm",parentID:"3st1jtGm2QXeXAbv",fieldValues:[{fieldID:"field002",value:"…"}]})
get_onesql_grammar_help({}) 后 jira_search({query:"SELECT uuid, field001, field903 FROM issue WHERE field006 = 'ADV' LIMIT 1000, 50"})
get_issue_executable_workflows({issueID:"…"}) 后 jira_transition_issue({id:"…",issueID:"…"})
~~~
## figma · Figma MCP

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | Design写官方设计；Frontend/Acceptance读取节点/令牌/截图对照。 |
| 适用角色 | ui_ux_designer、vue_developer、acceptance |
| 版本要求 | 官方fileKey=HMQcM06vmEIs2vjctF2Hjo；先create_session；按动作加载对应Skill。 |
| 历史观察 | 工具schema可见；本轮未验证官方文件访问/编辑，不记已就绪 |
| 安装与前提 | 复用现有MCP和插件Skills；文件权限错误时whoami诊断；本阶段不写设计/创建文件。 |
| 调用前置 | 先读适用技能；写操作需要对应用户授权和文件编辑权限 |
| 输入与参数 | 实际fileKey/nodeId/sessionId；明确读/写范围，Figma节点写权不由本地目录自动授予。 |
| 输出与解析 | 节点/变量/组件引用/截图/工具错误；截图不是可编辑节点交付。 |
| 错误处理 | 未授权/额度不足/节点失效BLOCKED，保留本地规格；不静默新建文件或生成图替代唯一设计源。 |
| 替代与限制 | 本地设计规格可作为待审输入；不能据此通过Figma一致性验收。 |
| 许可与使用限制 | Figma服务条款与座席/AI额度，付费生成按工具要求确认；本轮不调用付费生成。 |

安装/可用性检查（按需运行）：

~~~text
create_session({fileKey:"HMQcM06vmEIs2vjctF2Hjo",description:"当前任务"})；后续均用返回sessionId；无nodeId先get_metadata列页面。
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
search_design_system({fileKey:"HMQcM06vmEIs2vjctF2Hjo",sessionId:"返回的UUID",queries:[{entity:"component",query:"已确认需求的组件名"}]})
# get_design_context与use_figma分别先加载对应Skill；nodeId使用实际读取结果
~~~

## agent-system · 仓库治理脚本

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 共享任务包检查、目录冲突、固定argv运行、工具状态和证据汇总。 |
| 适用角色 | product_manager、solution_architect、ui_ux_designer、java_developer、vue_developer、code_reviewer、ai_test_engineer、security_engineer、devops_engineer、tech_writer、main_orchestrator、acceptance |
| 版本要求 | 先适配12角色/17领域/59项范围，再重新验证；现实现不具备全规则强制能力。 |
| 历史观察 | Python脚本和注册表存在；旧80/104项验证过期；21个历史单测曾通过 |
| 安装与前提 | 仓库代码无需额外安装；依赖Python标准库；新功能/安全缺陷按下一阶段最小补丁和测试修复。 |
| 调用前置 | 从仓库根运行，输出仅 .artifacts/agent-system |
| 输入与参数 | 真实任务JSON、角色写域、规范版本、Workflow/命令ID；禁shell串接。 |
| 输出与解析 | status/errors、命令manifest、输入hash、stdout/stderr；run_status≠task_status，验收者独立判定。 |
| 错误处理 | 未知字段/非对象/路径/目标边界未完全防御；输入hash覆盖不足、Newman目标不一致；修前不能扩展执行范围。 |
| 替代与限制 | 人工读取文件和原始命令结果可有限复核；不声称替代机器权限守卫。 |
| 许可与使用限制 | 仓库内部脚本许可证以项目LICENSE为准；未确认对外发布许可。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath .agent/tools/task_packet.py
Test-Path -LiteralPath .agent/tools/run_task.py
Test-Path -LiteralPath agents/tools/registry.json
py -3 --version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json agents/tasks/ADV-12-GATES.json --parallel
# 修复并获准进入实施验证后：py -3 .agent/tools/run_task.py agents/tasks/ADV-12-HEALTH.json --commands health-regression
~~~

## sonar · SonarQube / SonarScanner

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 代码质量与规则分析；Code Quality维护误报和最终Quality Gate证据 |
| 适用角色 | code_reviewer、security_engineer、devops_engineer |
| 版本要求 | 复用已有服务与 scripts/sonar-scan.ps1；实际服务/Edition/Scanner/Maven插件版本先核兼容，不自动升级 |
| 历史观察 | 本地扫描脚本及sonar-project.properties存在；本次未探测服务、认证或扫描结果 |
| 安装与前提 | 复用既有平台/组织固定版本；缺CLI先检查脚本已有Maven回退，固定插件版本并核许可后再使用 |
| 调用前置 | 授权测试服务、实际项目key、SONAR_TOKEN从受控环境注入；本轮只设计不扫描 |
| 输入与参数 | 实际服务地址、项目key、待分析代码/coverage输入摘要；Token不得打印 |
| 输出与解析 | report-task.txt的ceTaskId→计算SUCCESS返回analysisId→该analysisId的Quality Gate status/conditions。当前脚本上传成功不代表Gate已通过 |
| 错误处理 | 计算失败为执行失败；Gate ERROR为FAIL；认证/超时/无法对应本次analysis为BLOCKED；保存原始输出不继承旧分析 |
| 替代与限制 | 已授权CI可运行同一固定输入并返回本次analysis证据；离线评审不能替代正式Sonar门禁 |
| 许可与使用限制 | 服务Edition/版本和Scanner各按实际发行包条款核实；本轮未做许可确认 |

安装/可用性检查（按需运行）：

~~~text
Get-Command sonar-scanner -ErrorAction SilentlyContinue
Get-Content -LiteralPath scripts/sonar-scan.ps1
Get-Content -LiteralPath sonar-project.properties
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
powershell -File scripts/sonar-scan.ps1 -SonarHostUrl http://localhost:9000 -ProjectKey ai-demo-v2
~~~

## security-gates · 安全静态门禁三件套

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 静态安全与代码模式门禁（ADV-127 移植自 V1）：GW-SEC 12类安全规则基线增量、ast-grep AST 规则、Semgrep vue/JS 规则；security_engineer 与 code_reviewer 共享。 |
| 适用角色 | security_engineer、code_reviewer |
| 版本要求 | 脚本随仓库演进；ast-grep/Semgrep 引擎 CLI 未装（未授权不安装），激活时固定版本。 |
| 历史观察 | 2026-11-22 ADV-127 实测：GW-SEC 建基线 47条/87处 后复跑退出 0；ast_grep_gate 负例退出 1 阻断生效。 |
| 安装与前提 | 仓库自带；py -3 >=3.11；从仓库根运行；ast-grep/semgrep CLI 装好后各跑一次 scan + gate --update-baseline 激活空基线。 |
| 调用前置 | 基线文件与脚本同目录；整改缩量后 --update-baseline 重建并随代码同批提交。 |
| 输入与参数 | 授权扫描源码（api/**、common/**、gateway/**、frontend/**）；基线 TSV/TXT；不接收凭据文件。 |
| 输出与解析 | 退出 0=无新增违规；>0=新增违规清单（规则/文件/行/P级）。 |
| 错误处理 | 新增违规必须整改或 allowlist 说明误报；基线漂移按 CIC-01 归因；禁止重跑碰运气/降门禁/扩基线遮丑；执行错误不冒充通过。 |
| 替代与限制 | 人工评审可并行不能替代基线增量门禁；Sonar 质量面不同互不替代。 |
| 许可与使用限制 | 仓库内部脚本以项目 LICENSE 为准；规则条款引用 docs/standards/security；引擎许可启用时另核。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path quality/security/check_code_security.py
py -3 quality/security/check_code_security.py --help
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
py -3 quality/security/check_code_security.py
py -3 quality/security/check_code_security.py --update-baseline  # 整改缩量后重建
~~~

## gitnexus · GitNexus 代码知识图谱

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 代码知识图谱（ADV-127 接入）：变更影响面 detect-changes、符号爆炸半径 impact、符号 360° 视图 context、索引新鲜度 status；架构影响分析/开发自检/评审范围圈定/回归推导的图谱级证据。 |
| 适用角色 | solution_architect、java_developer、vue_developer、code_reviewer、ai_test_engineer、security_engineer、main_orchestrator |
| 版本要求 | 固定 1.6.x；Node >=22.18（便携 D:/data/tools/node22）；CLI 入口与索引 analyzer identity 必须同源（全局 dist 入口，不用 run.cjs 自举）。 |
| 历史观察 | 2026-11-22 ADV-127 实测：v2 索引建成；version 探测 1.6.12 退出 0；detect-changes 真实改动面输出三行退出 0；status 耗时 30~60s。 |
| 安装与前提 | 本机已装 gitnexus@1.6.12；缺失时经组织批准 npm install -g 固定版本；索引 .gitnexus/（gitignored），analyze 建立后查询可用；analyze 与查询不并发。 |
| 调用前置 | 统一走 scripts/gitnexus.ps1（自动前置 Git mingw64 修复 FTS）；调用方超时预算 ≥120s。 |
| 输入与参数 | impact/context 需 -Symbol；detect-changes 用 git 状态或 -BaseRef（-Scope compare）；不外传代码。 |
| 输出与解析 | detect-changes 解析 Changes/Affected processes/Risk level 三行；impact/context 输出符号关系与执行流；status 输出 up-to-date/stale。 |
| 错误处理 | 退出 2 为 HIGH/CRITICAL/UNKNOWN 需人工确认；UNKNOWN 视为未解决不得当低风险；索引未建/过期先 analyze。 |
| 替代与限制 | rg 文本检索可部分替代符号查找，但不能给出执行流与影响面。 |
| 许可与使用限制 | GitNexus 条款随发行包核验；索引数据仅本地。 |

安装/可用性检查（按需运行）：

~~~text
powershell -NoProfile -File scripts/gitnexus.ps1 version
powershell -NoProfile -File scripts/gitnexus.ps1 status
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
powershell -NoProfile -File scripts/gitnexus.ps1 analyze [-Force]
powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all
powershell -NoProfile -File scripts/gitnexus.ps1 impact -Symbol <name>
powershell -NoProfile -File scripts/gitnexus.ps1 context -Symbol <name> [-Content]
~~~

## kodus · Kodus MCP / CLI review

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | AI 代码审查平台（ADV-144 接入，自托管 2.1.27）：MCP 端点提供 22 个 KODUS_* 工具（PR/commit 审查结果读取、Kody 规则、记忆、Issue 管理）；CLI POST /cli/review 主动触发 diff/commit 审查（异步返回 jobId）。 |
| 适用角色 | code_reviewer、security_engineer、java_developer、vue_developer、main_orchestrator |
| 版本要求 | 固定 2.1.27 自托管（ghcr.io/kodustech/kodus-ai-api）；升级时同步 MCP 工具面变化。 |
| 历史观察 | 2026-11-28 实测：GitHub 集成绑定成功（integrations platform=GITHUB）；仓库 beanchan123321/ai-demo-v2 注册并创建 webhook；CLI 触发审查 jobId COMPLETED 19.4s filesAnalyzed=1 issues=0。 |
| 安装与前提 | Docker Compose 自托管（ai-quality-platform，profile=quality）；api:13331、webhooks:13333；GitHub PAT 绑定 beanchan123321/ai-demo-v2；MCP 端点 API_MCP_SERVER_ENABLED=true；LLM 走本机 zcode 网关 glm-5.3-flash。 |
| 调用前置 | 栈运行且端口可达；CLI key 从受控配置读取（header x-team-key），不得入 Git 或日志；审查 payload 需 diff 文本 + branch/commitSha/gitRemote。 |
| 输入与参数 | diff（必填）、branch、commitSha、gitRemote、userEmail；不接收凭据文件。 |
| 输出与解析 | 触发返回 jobId+PENDING；查询 GET /cli/review/jobs/<jobId> 返回 status(PENDING/PROCESSING/COMPLETED/FAILED)+result.issues[]+summary+duration+filesAnalyzed；MCP 侧 KODUS_LIST_PULL_REQUESTS/KODUS_GET_PULL_REQUEST/KODUS_LIST_KODY_ISSUES 读取 PR/issue/rule 详情。 |
| 错误处理 | 栈未起/端口不通为 BLOCKED；LLM 网关失败查 kodus_api 日志（走 zcode 网关状态）；触发后 FAILED 查 payload 合法性与仓库注册状态。 |
| 替代与限制 | ocr（open-code-review CLI）提供本地 diff 评审，两者按场景互补；Sonar 覆盖静态规则面，互不替代。Webhook 走 GitHub 云端回调，内网环境自动触发受限，需内网穿透或 GitHub Enterprise 才能真正生效。 |
| 许可与使用限制 | Kodus 社区版自托管条款；数据不出内网；CLI key 不得泄露。 |

安装/可用性检查（按需运行）：

~~~text
POST http://127.0.0.1:13331/mcp (initialize 返回 serverInfo=kodus-code-management)
GET http://127.0.0.1:13331/cli/review/jobs/<jobId>
docker ps --filter name=kodus
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
# MCP：配置 kodus server url http://127.0.0.1:13331/mcp 后调用 KODUS_* 工具
# CLI 触发审查：
curl -X POST "http://127.0.0.1:13331/cli/review?teamId=<TEAM_ID>" \
  -H "x-team-key: <CLI_KEY>" -H "x-kodus-async: true" \
  -H "Content-Type: application/json" \
  --data-binary @payload.json  # {diff, branch, commitSha, gitRemote, userEmail}
~~~

## ocr · OpenCodeReview CLI（阿里）

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | 本地 diff 评审 CLI（ADV-144 接入）：读取 git diff（工作区/分支区间/指定 commit）交给可配置 LLM 生成评审意见；delegate 模式输出评审规格供宿主 Agent 分派（无需 LLM）；rules/scan 子命令做规则调试与整文件扫描。 |
| 适用角色 | code_reviewer、java_developer、vue_developer |
| 版本要求 | 固定 1.14.x；升级先核 delegate/review 接口兼容。 |
| 历史观察 | 2026-11-28 实测：v1.14.4 版本探测成功；config.json provider=zcode 已生效。 |
| 安装与前提 | npm 全局 @alibaba-group/open-code-review；LLM 配置固化 ~/.opencodereview/config.json（provider=zcode，url=http://127.0.0.1:18080/v1，model=glm-5.3-flash）；在仓库根运行以读取 git diff。 |
| 调用前置 | 仓库根为 cwd；有 diff 可读；LLM 网关可达。 |
| 输入与参数 | git diff（自动读取）、可选 --analysis/--format json/--commit/--from/--to；不得读取凭据文件；LLM 走配置内 provider。 |
| 输出与解析 | 结构化评审意见/JSON（含发现、位置、建议）；session 可用 ocr session 查看；delegate 输出规则与文件分组清单。 |
| 错误处理 | 无 diff 为 NOT_RUN；LLM 网关不可达为 BLOCKED；配置错误查 ~/.opencodereview/config.json；session 数据在 ~/.opencodereview/sessions。 |
| 替代与限制 | Kodus 提供平台级审查与规则沉淀；纯静态规则面由 Sonar/security-gates 覆盖。 |
| 许可与使用限制 | 阿里开源条款随发行包核验；源码只在本机与 LLM 网关间传输，不外传云端。 |

安装/可用性检查（按需运行）：

~~~text
ocr --version
ocr delegate preview  # 无 LLM 预览待评审文件
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
ocr review                          # 工作区评审
ocr review --from main --to <branch> --analysis --format json
ocr review --commit HEAD            # 指定 commit
ocr delegate rule <file> --background-file ./docs/requirements.md  # 规则调试
~~~

## testgen · EvoLLM 混合单测生成（quality/testgen）

| 项目 | 执行规则 |
| --- | --- |
| 用途与场景 | EvoLLM 式混合单测生成引擎（ADV-151 接入，源 V1 quality-platform/testgen）：llm 模式纯 LLM 生成 JUnit5+Mockito 用例（含覆盖率反馈迭代），evo 模式 ModernEvoSuite 进化骨架（实测支持 Java 25），hybrid 模式先 evo 骨架后 LLM 补业务断言并统一转 JUnit5。覆盖单元测试编写环节，与 JMeter（性能）、Playwright（UI/E2E）、newman（接口合同）互补。 |
| 适用角色 | ai_test_engineer、java_developer |
| 版本要求 | 仓库内版本随 Git 管理（quality/testgen/）；EvoSuite 官方 1.2.0 不支持 Java 21+，进化引擎固定走本机 ModernEvoSuite 构建产物，不引入官方 1.2.0。 |
| 历史观察 | 2026-11-29 冒烟实测：bash testgen.sh llm -c com.aidemo.common.auth.InternalAuthToken 退出 0，glm-5.3-flash 一次成功（Token 用量 7523），产物为合法 JUnit5+Mockito 文件。 |
| 安装与前提 | 仓库内资产随 Git 分发；凭据在仓库根 .env.quality.local（AI_GATEWAY_BASE_URL=http://127.0.0.1:18080/v1 / AI_GATEWAY_API_KEY / AI_GATEWAY_MODEL_PRIMARY=glm-5.3-flash，gitignore 不入库）；Git Bash（C:\Program Files\Git\bin\bash.exe）可用；evo/hybrid 需 D:/data/tools/ModernEvoSuite 与被测模块已编译 classpath。 |
| 调用前置 | 仓库根为 cwd；凭据三键就位；被测类 FQCN 在已编译模块内。 |
| 输入与参数 | 被测类 FQCN（-c）+ 可选 classpath（-cp）；LLM 侧读取被测类源码与 EvoSuite 脚手架/覆盖率缺口；不得把凭据文件作为输入。 |
| 输出与解析 | quality/testgen/out/<时间戳>/ 下 JUnit5 测试文件 + meta.json（模型、Token 用量、重试记录）；evo 模式额外产出 evosuite-tests/ 与统计 CSV。 |
| 错误处理 | 凭据缺失或网关不可达为 BLOCKED；全模型尝试失败输出 attempts 证据并退出非 0；产物编译验证 FAIL 表示不可直接采用需人工修复。 |
| 替代与限制 | 人工编写单测仍为主路径；testgen 产物仅为编写引擎辅助，正式入库必须人工批准（审批红线：AI 生成测试永不直写 src/test，一律落 out/ 暂存）。 |
| 许可与使用限制 | 项目自有资产；LLM 侧走本机 zcode 网关（glm-5.3-flash），源码不外传云端。 |

安装/可用性检查（按需运行）：

~~~text
Test-Path -LiteralPath quality/testgen/testgen.sh
Test-Path -LiteralPath quality/testgen/llm-gen.mjs
& 'C:\Program Files\Git\bin\bash.exe' --version
~~~

调用示例（目标/数据/写副作用须落在任务授权范围）：

~~~text
bash quality/testgen/testgen.sh llm -c <FQCN>                            # LLM 生成（Java 25 可用）
bash quality/testgen/testgen.sh evo -c <FQCN> -cp <classpath>           # ModernEvoSuite 进化骨架
bash quality/testgen/testgen.sh hybrid -c <FQCN> -cp <classpath>        # evo 骨架 → LLM 补断言转 JUnit5
bash quality/testgen/testgen.sh verify                                  # 暂存产物编译验证
~~~

## Sonar本次分析关联
分析前固定输入摘要；从本次生成的report-task.txt读取ceTaskId；用实际服务支持的GET /api/ce/task?id=<ceTaskId>有限查询，SUCCESS后只用该analysisId读取GET /api/qualitygates/project_status?analysisId=<analysisId>。记录task/run、ceTaskId、analysisId、Gate状态、conditions和脱敏响应。HTTP200或Scanner退出0不代表Gate通过；输入变更使结果过期。原脚本未闭环等待，本轮不改脚本、不执行扫描；相关能力保持待真实验证。

## 固定命令入口

命令ID由 registry.json 映射固定argv，不接受任意shell串。run_task.py只执行明确选定命令，不因注册就运行全部。完整自动运行器尚有证据摘要/目标防御待补，见未完成清单；当前设计验收直接运行纯静态verify即可。

| ID | 调用 | 结果解释 |
| --- | --- | --- |
| java-compile | mvn -s .mvn/settings-v2.xml -q -DskipTests compile | 退出 0，类文件生成；compile 不替代测试 |
| java-verify | mvn -s .mvn/settings-v2.xml -q verify | Surefire 有发现数，JaCoCo 达标，SBOM 生成；保留首个错误，不改阈值 |
| lint-js | npm run lint:js | 退出 0，warnings=0；空源码不证明功能 |
| lint-css | npm run lint:css | 退出 0；记录是否空输入；不代替 token 验收 |
| e2e-list | npm run test:e2e -- --list | 列出有效测试；只证明发现，不是执行成功 |
| health-smoke | npm run test:e2e -- --grep AC-HEALTH --retries=0 | 1 个健康断言通过 HTTP200 + UP；404/401/DOWN/坏JSON 必须失败 |
| health-regression | node quality/agent-system/health-regression.mjs | 好响应通过，坏响应触发真实命令失败；负例失败是预期，需外层确认 |
| api-smoke | npm run test:api | 有效 API 请求与断言通过；网络错误不可跳过 |
| system-verify | py -3 .agent/tools/verify_agents.py | 纯文件语法、角色/工具/规范/Workflow/批准摘要一致；无业务运行与工具全量探测；配置校验不证明业务通过 |
| system-tests | py -3 -m unittest discover -s quality/agent-system -p test_*.py -v | 有发现数且正/负用例通过；失败保留日志 |
| tool-probe | py -3 .agent/tools/probe_tools.py | 逐工具报告 installed/broken/missing/unverified；探测不代表服务已授权 |
| docker-config | docker compose config --quiet | 有 Compose 且配置有效；本仓库暂无 Compose，不能声称通过 |
| design-verify | py -3 .agent/tools/verify_agents.py | 纯文件语法、角色/工具/规范/Workflow/批准摘要一致；无业务运行与工具全量探测；配置校验不证明业务通过 |
| gitnexus-analyze | powershell -NoProfile -File scripts/gitnexus.ps1 analyze | 退出 0，.gitnexus/ 代码图谱增量/全量重建完成（--index-only） |
| gitnexus-status | powershell -NoProfile -File scripts/gitnexus.ps1 status | 输出 up-to-date 为通过；stale 提示先执行 gitnexus-analyze |
| gitnexus-detect-changes | powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all | 退出 0 且输出 Changes/Affected processes/Risk level；退出 2 为 HIGH/CRITICAL/UNKNOWN 需人工确认 |
| quality-run-all | powershell -NoProfile -File scripts/quality-run-all.ps1 | 七步质量检查（图谱→安全门禁→Maven→前端Lint→vue-review→治理校验→Sonar）完成，报告写 .artifacts/quality-reports/summary.md |



## 用户授权本地提交

Git工具复用既有Git，Node脚本仅执行本地授权校验，不增加工具产品。版本Node>=22（本机22.14.0）；无新增第三方依赖。先用Get-Command git,node检查路径，git --version、node --version检查可用性。授权记录器、参数、正反例、限制及审计见[Hook使用说明](../../docs/agents/hook-update/README.md)。脚本输出授权ID/文件数/到期时间，失败退出1；缺实际用户授权不能调用记录器，缺记录时Git写入默认拒绝。替代方案为用户人工提交；Git GPL-2.0，Node MIT，本仓库脚本许可按仓库政策，不自行授予额外发行许可。

