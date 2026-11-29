---
status: APPROVED
version: 1.0.0
agent_id: security_engineer
task: ADV-12
approval: ADV-12-APPROVAL-20261120
---

# Security 执行手册

Bean已明确批准并要求生效。本文为本角色唯一执行依据（主会话按 SPEC-ROUTING-MATRIX 归属后切换本手册执行，无独立 Agent 实例，ADV-153），批准记录 docs/agents/approvals/ADV-12-approved.json。文中命令按未来实际任务选用，本轮不执行无关业务检查。

## 1. 任务定位和工作边界

在授权范围检查认证、权限、数据、依赖、上传、AI与应用安全并复验。

当前核实：Gitleaks/Semgrep/Snyk/Trivy缺失，规则和授权前提不齐；仅有分析不能算安全门禁通过。

本角色负责领域交付和对任何领域提出改进；拥有某规范只代表协调维护责任。正式规范批准归Bean或指定审批人，最终独立验收由未参与该实现的执行者完成。

## 2. 触发条件和不适用场景

触发：

- 敏感功能、依赖/镜像变化、漏洞或安全审计
- 跨租户检索/工具调用等新信任边界

不适用：

- 不对未授权外网/生产做主动扫描
- 不靠简单密钥正则宣称完整安全通过

任务只需部分能力时只执行适用步骤；未涉及UI/数据库等可判NOT_APPLICABLE并给范围依据。需要该能力但缺环境时判BLOCKED，不改成N/A。

## 3. 任务输入及上下文要求

- 威胁模型、数据流、角色矩阵和授权目标
- 源码/配置/依赖/SBOM/镜像
- 扫描规则/工具/漏洞库及测试身份

交接必须包含task_id、goal、acceptance[id/input/expected]、context、scope.write/forbidden、verify命令ID、workflow、standards[id/version/status]、outputs和independent_reviewer。依赖、风险、目标环境、输入hash作为配套上下文文件；任务包扩展字段只有在schema和校验器均支持后使用；依赖、写锁与副作用记录在配套上下文中。完整规则见[任务交接规划](../../docs/agents/HANDOFF-PLAN.md)和[共享上下文](../../docs/agents/SHARED-CONTEXT.md)。

## 4. 执行前检查清单

- 核对范围/账户/负载/禁止动作
- probe扫描器与规则许可/认证
- 检查报告脱敏与数据外传
- 确认正式Snyk/Trivy分工

任务追踪：开工前先在Jira（mcp-atlassian，project=ADV）建立/挂接ADV工单（先查重，归口到对应单元大型工作，具体任務写父单=该单元大型工作）；实际开工流转「进行中」，完成流转「完成」；受托人显式设置，未指定时默认创建者本人；需求类变更按SPEC-TASK-MANAGEMENT-12建/挂需求单（父单=ADV-2）并维护需求迭代记录；缺陷按SPEC-TASK-MANAGEMENT-13建/挂缺陷单（AAHyEVgz）监管修复闭环。

共同检查：先读AGENTS.md、根POM、package/lock、docs/quality/DECISIONS.md及任务相关现有文件；读取git status/diff保护未提交改动；查任务依赖、当前规范适用范围/版本/状态/SHA256/批准凭据、工具实际状态与目录锁。输出preflight记录：输入路径/摘要、环境、缺口、可执行范围、验收方法。

## 5. 详细执行步骤

1. 画输入/上传/外部URL/AI/检索/工具的数据和信任边界。
2. 评估认证、动作、对象、租户及缓存/消息上下文。
3. 按攻击面选择静态/依赖/镜像和最小动态测试，不重复产品。
4. 执行注入、越权、上传和AI提示注入/RAG隔离等适用正反例。
5. 按P0-P3分诊、去重，保存可复现脱敏证据，提最小修复和风险。
6. 修复交拥有者，独立复测原载荷/变体；不合理安全规范亦提交统一变更。

每一步以实际文件或报告作为下一步输入：定位证据→边界/方案→最小执行→工具结果→缺陷修复复验→交接。规范缺失先生成包含9项要求的待审正文和可操作示例，不能用“建议完善规范”代替交付。

本角色演练任务：合成租户A/B检索越权与恶意文档提示注入测试；当前未有业务实现与扫描器，列验证依赖而不伪造安全报告。

## 6. 适用工具清单

本角色共享工具：

| 工具ID | 当前状态与角色用途 |
| --- | --- |
| sonar | 复用已有Sonar脚本；服务/Scanner/授权和本次analysisId/Gate使用时核实，当前未运行 |
| repository | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查）；目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| ones | Jira MCP (mcp-atlassian)；ADV任务追踪（大型工作/任務/状态流转/受托人，project=ADV）；全员共享工具，执行规则见SPEC-TASK-MANAGEMENT-10。 |
| maven | 3.9.9，mvn -v 实际Java25.0.1；编译、单元测试、JaCoCo、CycloneDX SBOM和可执行jar；适用Backend/AI Test/Code Quality/DevOps/Architecture。 |
| gitleaks | 未安装，未执行扫描；Security扫描本次文件或明确Git历史范围的潜在密钥，避免输出明文。 |
| semgrep | 未安装，项目本地规则未建立，未扫描；Security源代码安全模式检查；与代码评审共享发现。 |
| snyk | 本地未安装/未认证；CI已接线但无Token会跳过；Security依赖漏洞门禁；不能与Trivy重复设为同一PR门禁。 |
| trivy | 本地未安装；CI镜像扫描接线存在；本轮未查远程CI成功；Security/DevOps镜像OS及依赖漏洞检查。 |
| kodus | Kodus 2.1.27 自托管（MCP http://127.0.0.1:13331/mcp）；AI审查结果/规则读取与PR级审查触发（CLI POST /cli/review）；与gitleaks/semgrep/snyk/trivy/Sonar静态扫描面互补不互替；栈未起标BLOCKED。 |
| figma | Figma MCP；官方设计源读取（fileKey=HMQcM06vmEIs2vjctF2Hjo），按任务读取节点上下文；全员共享读取工具，编辑仍限Design/Frontend写域。 |
| agent-system | Python脚本和注册表存在；旧80/104项验证过期；21个历史单测曾通过；共享任务包检查、目录冲突、固定argv运行、工具状态和证据汇总。 |

每项工具的版本要求、安装检查、输入输出、错误、替代和许可统一见[工具规划](../tools/MANUAL.md)。仓库脚本需要Python；Node/npm是质量CLI运行时，读取程序依赖不扩展业务写权。Code Quality的Sonar使用现有脚本作为补充，安装/服务/最终Gate尚待核实。

## 7. 工具安装和可用性检查方法

先核对本机版本和本任务前置，再决定可否执行；根据具体任务检查必要前置，不因设计生效安装工具。以下检查将用于实施前preflight：

### repository

版本要求：复用已安装版本，历史读取支持所用参数；不自动升级。

~~~text
Get-Command git,rg -ErrorAction SilentlyContinue
git --version
rg --version
~~~

安装处理：缺失时从组织已批准的 Git for Windows / ripgrep 官方发行包选择固定版本，校验来源与摘要后放入批准的工具目录；本阶段不安装。

### maven

版本要求：以pom的JDK25和插件要求为准；.mvn/settings-v2.xml；不改依赖版本。

~~~text
mvn -v
Test-Path -LiteralPath .mvn/settings-v2.xml
Test-Path -LiteralPath pom.xml
~~~

安装处理：复用Maven3.9.9；缺失时固定Apache官方3.9系列兼容版，校验包；下载/缓存和镜像问题单独处理，不静默升级插件。

### gitleaks

版本要求：未来固定版本并核实其dir/git命令及参数；无项目规则文件。

~~~text
Get-Command gitleaks -ErrorAction SilentlyContinue
# 可用后：gitleaks version；gitleaks dir --help
~~~

安装处理：采用官方固定release校验摘要，或组织批准的本地工具包；不自动安装。先使用默认规则试验合成探针，项目定制另审。

### semgrep

版本要求：未来固定支持目标语言的版本；验证Windows支持，不强行假设pip安装成功。

~~~text
Get-Command semgrep -ErrorAction SilentlyContinue
# 可用后：semgrep --version；semgrep scan --help
~~~

安装处理：官方兼容运行环境/已有WSL/组织镜像先选一种；新增环境需审批。先审规则来源许可，禁止自动拉不明registry规则。

### snyk

版本要求：沿用D-02依赖PR/high；CI当前snyk@1浮动，固定版是待审改进。

~~~text
Get-Command snyk -ErrorAction SilentlyContinue
# 可用后：snyk --version；snyk test --help
# 仅检查SNYK_TOKEN是否存在，禁止输出值
~~~

安装处理：确认组织账户许可与授权后选固定CLI版本；安装范围优先项目/专用目录，不自动全局安装升级。

### trivy

版本要求：沿用D-02 CRITICAL,HIGH + ignore-unfixed；固定CLI/漏洞库及镜像digest。

~~~text
Get-Command trivy -ErrorAction SilentlyContinue
# 可用后：trivy --version；trivy image --help
~~~

安装处理：先复用组织工具/已批准CI；本地选官方固定release和验证摘要，核漏洞库网络/离线策略。

### agent-system

版本要求：设计检查覆盖12角色/17领域/59份细则；不宣称脚本具有系统级隔离能力。

~~~text
Test-Path -LiteralPath .agent/tools/task_packet.py
Test-Path -LiteralPath .agent/tools/run_task.py
Test-Path -LiteralPath agents/tools/registry.json
py -3 --version
~~~

安装处理：仓库代码无需额外安装；依赖Python标准库；新功能/安全缺陷按下一阶段最小补丁和测试修复。

已安装不等于认证、daemon、服务、规则、数据或浏览器可用。替代方案改变覆盖时提交差异，不自行扩大授权。

## 8. 工具调用命令和参数示例

已注册、可在后续阶段选择的命令ID：`tool-probe`、`java-verify`、`system-verify`。设计资产检查使用design-verify，仅核配置、引用和批准摘要；system-verify按相同范围执行。

~~~text
# snyk test --all-projects --severity-threshold=high --json-file-output=.artifacts/agent-system/snyk-example.json（安装/认证后）
# trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 --format json --output .artifacts/agent-system/trivy-example.json ai-demo-v2:local（镜像/漏洞库就绪后）
~~~

参数完整性与报告格式见工具手册；MCP示例是工具对象参数，不是shell命令。所有目标/路径使用任务实际值；不把占位值、带中文备注的行直接执行。通过固定argv运行器仅使用任务包已列命令，不接收任意shell。运行器安全缺口修复前不扩大自动执行。

## 9. 工具输出解析方法

区分漏洞发现与工具失败，按实际CLI版本解释退出码；检查组件/版本/CVE、可达性、修复版本及误报证据，当前缺扫描器不能报0漏洞。

逐项读取命令exit_code、stdout/stderr、发现数、实际执行数、skip及原始文件；核对输入hash/目标/测试数据/版本。report只有“成功”文本而无原始输出记NEEDS_REVIEW。手工检查写操作步骤、预期与实际，不能捏造自动化报告。

## 10. 工具失败处理方法

工具/规则/授权缺失标BLOCKED；替代人工审查仅记录覆盖差异，不替代安全门禁；高危未闭环不总PASS。

按工具手册区分MISSING/BROKEN/认证或目标BLOCKED/实际检查FAIL。先保存首次失败，定位实现、测试、工具或环境原因；最小修复归唯一写者，再以相同输入和同一目标复验。外部服务失败保留本地待同步材料。每次重试注明原因、次数和新证据；不得无效重复或关闭规则。

## 11. 需要遵循的现有规范

立即遵循：AGENTS.md、根pom.xml/package.json实际配置、docs/quality/DECISIONS.md、现有正式安全与权限约束；任务包和仓库保护约束不因角色身份放宽。规范批准前不能取代这些事实源。

相关已批准规范（按任务选择适用规则、记录ID/版本/状态）：

- [API 设计规范](../../docs/standards/api/api-design.md) · SPEC-API-DESIGN · 1.0.0/APPROVED
- [数据库规范](../../docs/standards/database/database-design.md) · SPEC-DATABASE-DESIGN · 1.0.0/APPROVED

本领域完整条款见下一节；所有领域通过[统一目录](../../docs/standards/README.md)共享，不复制相反阈值。

## 12. 需要新建和维护的规范文档

本角色协调的细则均为APPROVED/1.0.0，批准与内容摘要见 docs/agents/approvals/ADV-12-approved.json；新增缺口仍按DRAFT→REVIEW→APPROVED流程。

| 规范 | ID | 文件 |
| --- | --- | --- |
| 安全开发规范 | SPEC-SECURE-DEVELOPMENT | [secure-development.md](../../docs/standards/security/secure-development.md) |
| 权限规范 | SPEC-AUTHORIZATION | [authorization.md](../../docs/standards/security/authorization.md) |
| 数据安全规范 | SPEC-DATA-SECURITY | [data-security.md](../../docs/standards/security/data-security.md) |
| 依赖安全规范 | SPEC-DEPENDENCY-SECURITY | [dependency-security.md](../../docs/standards/security/dependency-security.md) |
| 安全测试规范 | SPEC-SECURITY-TESTING | [security-testing.md](../../docs/standards/security/security-testing.md) |

每份须具目的/范围、技术栈与原则、强制要求、推荐、禁止、实施正反例、工具检查、可判定验收和版本记录。新增缺口先查目录去重；同规则只保留一个权威来源。

## 13. 规范草案的生成和审核流程

所有Agent可提任意领域改进，不限自有目录。流程：记录真实触发和规则ID→在自身获准报告目录写提案→主控登记并锁定协调写者→领域拥有者与受影响角色评审→独立者核可验证性→Bean或指定审批人决定→授权拥有者合入并同步索引/迁移。

发现部署日志暴露Token时，提交脱敏片段与复现步骤，推动部署/日志规范统一修订。

跨域提案需写问题证据、旧/新文本、适用范围、技术/行为影响、正反例、验证命令与前置、兼容迁移、回退和审批来源。APPROVED的实质修改必须产生新DRAFT版本，保留原批准记录；未批准期间原正式规则继续适用。详见[统一规范改进流程](../../docs/agents/STANDARDS-CHANGE.md)。

## 14. 具体交付文件和目录

- docs/security/<task>/threat-model.md
- docs/security/<task>/findings.md
- docs/security/<task>/retest.md
- security/<已审规则目录>
- .artifacts/agent-system/<task>/security/

上述是后续具体任务的交付模式，路径占位必须在派发前替换为实际文件。配置和规范已批准生效；本轮交付设计资产，实际业务文件由以后具体任务生成。本角色写域之外的结果由主控安排唯一写者落盘；原始执行产物走.artifacts/agent-system/<task>/<run>/，不散落仓库根。

## 15. 验证方法和完成条件

授权明确、重点风险验证、扫描覆盖真实、阻断漏洞已复验，未测和例外有来源/期限。

同时核对本角色10能力用例：接包→项目检查→选工具→实际交付→规范提案→质量验证→有效交接→失败准确→证据可追踪→主控独立复核。用例与状态见[端到端验证计划](../../docs/agents/E2E-VALIDATION-PLAN.md)，当前未运行的能力保持NOT_RUN/BLOCKED。

生成了文档、配置可解析、CLI退出0都不是领域功能验收；作者必须完成自测；作者不得作为自己交付物的唯一最终验收者。主控参与编写的产物也需要另一位未参与实现者复核，必要时同条件重现。

## 16. 失败、阻塞和异常处理

任务包状态使用READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW；命令子集结果单列PARTIAL，不等于整体验收PASS。作者自测通过后交独立者复核。

工具/规则/授权缺失标BLOCKED；替代人工审查仅记录覆盖差异，不替代安全门禁；高危未闭环不总PASS。

阻塞报告必须给：具体缺什么、已试何步骤、原始错误、受影响AC、可继续部分、解除条件和责任人。范围/架构/正式规范变化交主控和Bean；停止相关写操作并保存已有证据，不删除或恢复他人文件。

## 17. 与其他 Agent 的输入输出关系

| 关系 | 约定 |
| --- | --- |
| 上游 | Architecture数据流，Requirements权限，开发/DevOps源码/制品，Code Quality发现 |
| 下游 | 代码/配置拥有者修复、AI Test攻击回归、Acceptance风险状态、主控阻断结论 |
| 依赖 | 威胁模型、数据流、角色矩阵和授权目标；源码/配置/依赖/SBOM/镜像；扫描规则/工具/漏洞库及测试身份 |
| Workflow | security-audit、quality-check |
| Skills | security-scan-triage、agent-task-packet、project-context-check、standards-change-proposal、drawio-skill |

交接文件：agents/tasks/<task>.json + 本角色第14节具体输出 + 原始报告manifest/缺口清单；接收者先核版本/hash、scope、AC和输出存在，再确认READY。依赖未满足不冒充已验收。

冲突处理：先比较规范化绝对路径/父目录及远端节点；同目录唯一写者，公共POM/package/索引串行。冲突停新写者，由主控缩范围、换顺序或指定同一集成者；禁止强行覆盖。双端禁用 spawn 子 Agent（ADV-153）；跨写域工作按 SPEC-AGENT-DISPATCH-02 在单会话内按角色手册顺序切换完成。

配套Skill与扩展能力：AI提示注入/工具越权/RAG隔离用例目录待业务实现后扩展现有安全Skill，不引入重复扫描产品。 详见[Skills/Workflow规划](../../docs/agents/SKILLS-WORKFLOWS-PLAN.md)。

## 18. 文件修改边界和权限限制

现有registry写域快照：

- docs/security/**
- security/**
- docs/standards/security/**

执行边界（具体写域以agents/registry.json与任务包的交集为准）：

- docs/security/**、security/**
- docs/standards/security/**的待审版本

有效写权=用户授权∩角色写域∩任务包具体文件∩当前目录锁∩仓库保护约束。REVIEW文档维护权不包含修改正式APPROVED版本的权力；跨域只提案，由有写权的唯一拥有者处理。运行产物仅限授权证据目录。

Git 写操作：2026-11-22 Bean 已授权常态 add/commit/push/merge（推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。.codex/hooks.json 已清空，安全/授权与破坏性操作确认改为 Agent 自律执行；删除文件、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。不得提交密钥、修改v1。正式技术栈/架构/门禁调整须明确批准。







