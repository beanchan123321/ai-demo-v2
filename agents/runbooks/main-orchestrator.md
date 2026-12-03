---
status: APPROVED
version: 1.0.0
agent_id: main_orchestrator
task: ADV-12
approval: ADV-12-APPROVAL-20261120
---

# Main Orchestrator 执行手册

Bean已明确批准并要求生效。本文为本角色唯一执行依据（主会话按 SPEC-ROUTING-MATRIX 归属后切换本手册执行，无独立 Agent 实例，ADV-153），批准记录 docs/agents/approvals/ADV-12-approved.json。文中命令按未来实际任务选用，本轮不执行无关业务检查。

## 1. 任务定位和工作边界

把业务目标转为有边界的任务图，按证据调度、整合并组织最终验收。

当前核实：新增配置和手册已存在，纯静态验证已按12角色注册表检查，controller保留为兼容别名；当前会话未证实新配置加载。主控组织验收，不自签所有结果。

本角色负责领域交付和对任何领域提出改进；拥有某规范只代表协调维护责任。正式规范批准归Bean或指定审批人，最终独立验收由未参与该实现的执行者完成。

## 2. 触发条件和不适用场景

触发：

- 业务目标跨两个以上领域或存在依赖
- 任务失败、冲突、范围变化或交付整合

不适用：

- 不因小文档/单点修复启动所有Agent
- 不代替领域审批、独立验收或生产操作审批

任务只需部分能力时只执行适用步骤；未涉及UI/数据库等可判NOT_APPLICABLE并给范围依据。需要该能力但缺环境时判BLOCKED，不改成N/A。

## 3. 任务输入及上下文要求

- 用户目标、优先级与授权范围
- AGENTS、POM、正式质量决策、git现状
- 共享上下文、任务包、工具快照和各单元原始证据

交接必须包含task_id、goal、acceptance[id/input/expected]、context、scope.write/forbidden、verify命令ID、workflow、standards[id/version/status]、outputs和independent_reviewer。依赖、风险、目标环境、输入hash作为配套上下文文件；任务包扩展字段只有在schema和校验器均支持后使用；依赖、写锁与副作用记录在配套上下文中。完整规则见[任务交接规划](../../docs/agents/HANDOFF-PLAN.md)和[共享上下文](../../docs/agents/SHARED-CONTEXT.md)。

## 4. 执行前检查清单

- 记录已有未提交改动与受保护文件
- 识别最小Workflow和必需单元，不按数量调度
- 明确业务待决项/AC/依赖和独立验收者
- 核对同目录写锁及工具真实可用性

任务追踪：开工前先在Jira（mcp-atlassian，project=ADV）完成Phase 0层级绑定——先`who_am_i`验权并JQL查重，再用`project = ADV AND issuetype = Epic`定位大型工作`epic_key`（无匹配先建Epic或暂停询问用户）；需求/特性/跨写域重构在`epic_key`下建/挂`Story`（parent=epic_key），再按写域拆出执行`Task`/`Sub-task`（parent=story_key）；纯技术/单写域小任务可直接建`Task`（parent=epic_key，story_key可空）。`task_key`不得等于`epic_key`或`story_key`，禁止只建Story不建执行任务。开工前把当前`task_key`（及`story_key`）流转「进行中」并写`agents/tasks/.active-task.json`（epic_key/story_key/task_key/status="In Progress"）；每完成一个写域任务先回写证据并流转Done，再切换下一个task_key，全部完成后流转story_key至Done并清理active指针；受托人显式设置，未指定时默认创建者本人；需求类变更按SPEC-TASK-MANAGEMENT-12建/挂需求单并维护需求迭代记录；缺陷按SPEC-TASK-MANAGEMENT-13建/挂缺陷单（AAHyEVgz）监管修复闭环；完整层级门禁见SPEC-TASK-MANAGEMENT-15。

共同检查：先读AGENTS.md、根POM、package/lock、docs/quality/DECISIONS.md及任务相关现有文件；读取git status/diff保护未提交改动；查任务依赖、当前规范适用范围/版本/状态/SHA256/批准凭据、工具实际状态与目录锁。输出preflight记录：输入路径/摘要、环境、缺口、可执行范围、验收方法。

## 5. 详细执行步骤

1. 用git status/diff和rg读取目标调用链、配置、依赖与历史实现，产出现状证据。
2. 建立REQ/AC和文件范围；把未知分成可逆实现判断与需用户决定的业务/架构事项。
3. 按SPEC-ROUTING-MATRIX路由矩阵给每个交付文件归属责任单元；主控自做仅限QUICK且交付全部落在主控写域，其余生成任务包派发匹配单元。
4. 只在会话允许委派时调度；独立目录可并行，共享目录由唯一写者串行处理。
5. 跟踪状态及失败原因，阻塞项暂停依赖；发现规范缺口生成变更提案交领域拥有者。
6. 交付前运行route-audit核对每个交付文件归属与实际执行者一致（SELF-DONE例外留理由与复核记录），读取实际文件、原始报告、发现数和输入摘要，组织Acceptance复验后整合交付和未完成清单。

每一步以实际文件或报告作为下一步输入：定位证据→边界/方案→最小执行→工具结果→缺陷修复复验→交接。规范缺失先生成包含9项要求的待审正文和可操作示例，不能用“建议完善规范”代替交付。

本角色演练任务：复用ADV-12健康检查任务：检查404误判→交AI Test修断言/负例→Code Quality查证据失效→Acceptance复核→主控汇总，不能依据“子Agent说通过”收尾。

## 6. 适用工具清单

本角色共享工具：

| 工具ID | 当前状态与角色用途 |
| --- | --- |
| repository | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查）；目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| ones | Jira MCP (mcp-atlassian)；ADV任务追踪（大型工作/任務/状态流转/受托人，project=ADV）；全员共享工具，执行规则见SPEC-TASK-MANAGEMENT-10。 |
| ones | 2026-11-22 Jira / Notion迁移实测create/JQL/workflow流转成功（ADV-1~14）；权限每会话重核；全员共享任务追踪，记录需求/依赖/未完成，避免重复单据。 |
| figma | Figma MCP；官方设计源读取（fileKey=HMQcM06vmEIs2vjctF2Hjo），按任务读取节点上下文；全员共享读取工具，编辑仍限Design/Frontend写域。 |
| kodus | Kodus 2.1.27 自托管；PR/commit级AI审查发起（CLI POST /cli/review主动触发，异步jobId轮询）与结果读取（MCP KODUS_*）；开发完成后主动发起审查或按用户要求触发；正式审查归Code Quality/Security。 |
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

### ones

版本要求：调用当时工具schema；project=ADV，标识=ADV，Wiki pageId=41ec164a-7ba0-81eb-b830-f120b2292ea5。

~~~text
who_am_i({}) 返回 BeanChan/3st1jtGm 即连通；建单前用JQL查重；工具可见不等于授权成功。
~~~

安装处理：使用已配置Jira MCP (mcp-atlassian)连接；认证失效按连接器指引重连，不自行读取Token。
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

已注册、可在后续阶段选择的命令ID：`system-verify`、`system-tests`、`tool-probe`。设计资产检查使用design-verify，仅核配置、引用和批准摘要；system-verify按相同范围执行。

~~~text
py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
py -3 .agent/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json agents/tasks/ADV-12-GATES.json --parallel
~~~

参数完整性与报告格式见工具手册；MCP示例是工具对象参数，不是shell命令。所有目标/路径使用任务实际值；不把占位值、带中文备注的行直接执行。通过固定argv运行器仅使用任务包已列命令，不接收任意shell。运行器安全缺口修复前不扩大自动执行。

## 9. 工具输出解析方法

任务包退出0只证明结构/引用检查；manifest的run_status只代表命令，task_status需独立AC判定。PARTIAL/not_run/输入摘要变化均不能总判PASS。

逐项读取命令exit_code、stdout/stderr、发现数、实际执行数、skip及原始文件；核对输入hash/目标/测试数据/版本。report只有“成功”文本而无原始输出记NEEDS_REVIEW。手工检查写操作步骤、预期与实际，不能捏造自动化报告。

## 10. 工具失败处理方法

冲突退回唯一写者并重分任务；证据缺失保持NEEDS_REVIEW；必要依赖缺失保持BLOCKED并继续独立任务。

按工具手册区分MISSING/BROKEN/认证或目标BLOCKED/实际检查FAIL。先保存首次失败，定位实现、测试、工具或环境原因；最小修复归唯一写者，再以相同输入和同一目标复验。外部服务失败保留本地待同步材料。每次重试注明原因、次数和新证据；不得无效重复或关闭规则。

## 11. 需要遵循的现有规范

立即遵循：AGENTS.md、根pom.xml/package.json实际配置、docs/quality/DECISIONS.md、现有正式安全与权限约束；任务包和仓库保护约束不因角色身份放宽。规范批准前不能取代这些事实源。

相关已批准规范（按任务选择适用规则、记录ID/版本/状态）：

- [产品需求规范](../../docs/standards/product/product-requirements.md) · SPEC-PRODUCT-REQUIREMENTS · 1.0.0/APPROVED
- [业务流程规范](../../docs/standards/product/business-process.md) · SPEC-BUSINESS-PROCESS · 1.0.0/APPROVED
- [用户故事规范](../../docs/standards/product/user-stories.md) · SPEC-USER-STORIES · 1.0.0/APPROVED
- [验收标准规范](../../docs/standards/product/acceptance-criteria.md) · SPEC-ACCEPTANCE-CRITERIA · 1.0.0/APPROVED
- [系统架构规范](../../docs/standards/architecture/system-architecture.md) · SPEC-SYSTEM-ARCHITECTURE · 1.0.0/APPROVED
- [技术选型规范](../../docs/standards/architecture/technology-selection.md) · SPEC-TECHNOLOGY-SELECTION · 1.0.0/APPROVED
- [代码质量规范](../../docs/standards/testing/code-quality.md) · SPEC-CODE-QUALITY · 1.0.0/APPROVED
- [Sonar 规则规范](../../docs/standards/testing/sonar-rules.md) · SPEC-SONAR-RULES · 1.0.0/APPROVED
- [Code Review 规范](../../docs/standards/testing/code-review.md) · SPEC-CODE-REVIEW · 1.0.0/APPROVED
- [质量门禁规范](../../docs/standards/testing/quality-gates.md) · SPEC-QUALITY-GATES · 1.0.0/APPROVED
- [测试策略规范](../../docs/standards/testing/test-strategy.md) · SPEC-TEST-STRATEGY · 1.0.0/APPROVED
- [测试用例规范](../../docs/standards/testing/test-cases.md) · SPEC-TEST-CASES · 1.0.0/APPROVED
- [单元测试规范](../../docs/standards/testing/unit-tests.md) · SPEC-UNIT-TESTS · 1.0.0/APPROVED
- [API 测试规范](../../docs/standards/testing/api-tests.md) · SPEC-API-TESTS · 1.0.0/APPROVED
- [UI 自动化规范](../../docs/standards/testing/ui-automation.md) · SPEC-UI-AUTOMATION · 1.0.0/APPROVED
- [回归测试规范](../../docs/standards/testing/regression-testing.md) · SPEC-REGRESSION-TESTING · 1.0.0/APPROVED
- [文档结构规范](../../docs/standards/documentation/documentation-structure.md) · SPEC-DOCUMENTATION-STRUCTURE · 1.0.0/APPROVED
- [文档编写规范](../../docs/standards/documentation/documentation-writing.md) · SPEC-DOCUMENTATION-WRITING · 1.0.0/APPROVED
- [文档版本规范](../../docs/standards/documentation/documentation-versioning.md) · SPEC-DOCUMENTATION-VERSIONING · 1.0.0/APPROVED
- [文档同步规范](../../docs/standards/documentation/documentation-sync.md) · SPEC-DOCUMENTATION-SYNC · 1.0.0/APPROVED

本领域完整条款见下一节；所有领域通过[统一目录](../../docs/standards/README.md)共享，不复制相反阈值。

## 12. 需要新建和维护的规范文档

本角色协调的细则均为APPROVED/1.0.0，批准与内容摘要见 docs/agents/approvals/ADV-12-approved.json；新增缺口仍按DRAFT→REVIEW→APPROVED流程。

| 规范 | ID | 文件 |
| --- | --- | --- |
| Agent 调度规范 | SPEC-AGENT-DISPATCH | [agent-dispatch.md](../../docs/standards/orchestration/agent-dispatch.md) |
| 任务管理规范 | SPEC-TASK-MANAGEMENT | [task-management.md](../../docs/standards/orchestration/task-management.md) |
| 工作流规范 | SPEC-WORKFLOW-MANAGEMENT | [workflow-management.md](../../docs/standards/orchestration/workflow-management.md) |
| 交付验收规范 | SPEC-DELIVERY-ACCEPTANCE | [delivery-acceptance.md](../../docs/standards/orchestration/delivery-acceptance.md) |

每份须具目的/范围、技术栈与原则、强制要求、推荐、禁止、实施正反例、工具检查、可判定验收和版本记录。新增缺口先查目录去重；同规则只保留一个权威来源。

## 13. 规范草案的生成和审核流程

所有Agent可提任意领域改进，不限自有目录。流程：记录真实触发和规则ID→在自身获准报告目录写提案→主控登记并锁定协调写者→领域拥有者与受影响角色评审→独立者核可验证性→Bean或指定审批人决定→授权拥有者合入并同步索引/迁移。

调度发现同目录写冲突时提出目录锁细则改进，引用真实冲突包和被阻塞交付。

跨域提案需写问题证据、旧/新文本、适用范围、技术/行为影响、正反例、验证命令与前置、兼容迁移、回退和审批来源。APPROVED的实质修改必须产生新DRAFT版本，保留原批准记录；未批准期间原正式规则继续适用。详见[统一规范改进流程](../../docs/agents/STANDARDS-CHANGE.md)。

## 14. 具体交付文件和目录

- agents/tasks/<task>.json
- docs/agents/<task>/PLAN.md
- docs/agents/<task>/DELIVERY.md
- docs/agents/<task>/UNFINISHED.md

上述是后续具体任务的交付模式，路径占位必须在派发前替换为实际文件。配置和规范已批准生效；本轮交付设计资产，实际业务文件由以后具体任务生成。本角色写域之外的结果由主控安排唯一写者落盘；原始执行产物走.artifacts/agent-system/<task>/<run>/，不散落仓库根。

## 15. 验证方法和完成条件

所有必需AC有有效实际证据，独立验收结果可查，未完成项和依赖准确，无越权变更。

同时核对本角色10能力用例：接包→项目检查→选工具→实际交付→规范提案→质量验证→有效交接→失败准确→证据可追踪→主控独立复核。用例与状态见[端到端验证计划](../../docs/agents/E2E-VALIDATION-PLAN.md)，当前未运行的能力保持NOT_RUN/BLOCKED。

生成了文档、配置可解析、CLI退出0都不是领域功能验收；作者必须完成自测；作者不得作为自己交付物的唯一最终验收者。主控参与编写的产物也需要另一位未参与实现者复核，必要时同条件重现。

## 16. 失败、阻塞和异常处理

任务包状态使用READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW；命令子集结果单列PARTIAL，不等于整体验收PASS。作者自测通过后交独立者复核。

冲突退回唯一写者并重分任务；证据缺失保持NEEDS_REVIEW；必要依赖缺失保持BLOCKED并继续独立任务。

阻塞报告必须给：具体缺什么、已试何步骤、原始错误、受影响AC、可继续部分、解除条件和责任人。范围/架构/正式规范变化交主控和Bean；停止相关写操作并保存已有证据，不删除或恢复他人文件。

## 17. 与其他 Agent 的输入输出关系

| 关系 | 约定 |
| --- | --- |
| 上游 | Bean的业务目标、约束、批准及优先级 |
| 下游 | Requirements/Architecture/Design/Backend/Frontend/Code Quality/AI Test/Security/DevOps/Documentation；独立结果交Acceptance |
| 依赖 | 用户目标、优先级与授权范围；AGENTS、POM、正式质量决策、git现状；共享上下文、任务包、工具快照和各单元原始证据 |
| Workflow | feature-development、bug-fixing、quality-check、documentation-sync |
| Skills | agent-task-packet、quality-gate-run、project-context-check、standards-change-proposal、drawio-skill |

交接文件：agents/tasks/<task>.json + 本角色第14节具体输出 + 原始报告manifest/缺口清单；接收者先核版本/hash、scope、AC和输出存在，再确认READY。依赖未满足不冒充已验收。

冲突处理：先比较规范化绝对路径/父目录及远端节点；同目录唯一写者，公共POM/package/索引串行。冲突停新写者，由主控缩范围、换顺序或指定同一集成者；禁止强行覆盖。双端禁用 spawn 子 Agent（ADV-153）；跨写域工作按 SPEC-AGENT-DISPATCH-02 在单会话内按角色手册顺序切换完成。

配套Skill与扩展能力：共享上下文快照与跨领域规范提案Skill；以现有任务包工具复用，不新增调度Agent。 详见[Skills/Workflow规划](../../docs/agents/SKILLS-WORKFLOWS-PLAN.md)。

## 18. 文件修改边界和权限限制

现有registry写域快照：

- docs/agents/**
- agents/**
- docs/references/**
- .agent/**
- docs/standards/orchestration/**

执行边界（具体写域以agents/registry.json与任务包的交集为准）：

- docs/agents/**（具体规划/交付文件）
- agents/**、docs/references/**、.agent/**（仅治理实施任务）
- docs/standards/orchestration/**的待审版本

有效写权=用户授权∩角色写域∩任务包具体文件∩当前目录锁∩仓库保护约束。REVIEW文档维护权不包含修改正式APPROVED版本的权力；跨域只提案，由有写权的唯一拥有者处理。运行产物仅限授权证据目录。

Git 写操作：2026-11-22 Bean 已授权常态 add/commit/push/merge（推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。.codex/hooks.json 已清空，安全/授权与破坏性操作确认改为 Agent 自律执行；删除文件、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。不得提交密钥、修改v1。正式技术栈/架构/门禁调整须明确批准。







