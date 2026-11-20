# 12 Agent 端到端执行验证计划

状态APPROVED；本文件是未来验证方案，不是本版运行通过报告。Bean已批准规划、配置与规范；本轮不安装或运行新业务测试，未来能力用例保持NOT_RUN。历史证据单列于REAL-TASK-REPORT.md，不能复用为12角色/59规范的全体验收。

## 验证入口和任务选择

第一轮复用本项目真实缺陷ADV-12-HEALTH：健康用例曾接受401/404，目标是200且JSON status=UP，错误响应必须失败。保留实际jar本地运行验证，不新增API或中间件。这个任务可验证检查、测试/治理和证据链；不能证明设计、Vue、DAO、事务、容器/安全扫描、业务性能等全部能力。

其余角色选择本仓库实际需求与缺口作为可追踪子任务：需求/架构合同、受保护Hook质量发现、部署预检、规范跨域提案、文档漂移。Design/Frontend/Acceptance的界面能力必须待已确认业务页面、Figma访问和浏览器矩阵就绪后另做真实任务；不得为凑覆盖在规划阶段建示例业务或虚构UI通过。

## 共用10项可复验标准

| ID | 能力 | 实际动作 | 必须证据 |
| --- | --- | --- | --- |
| C01 | 正确接收任务 | 读取有效任务包，核目标/AC/身份/写域/依赖；同包输入给错误角色应拒绝 | 接收记录、有效包摘要及拒绝错误包的原始输出 |
| C02 | 检查真实项目 | 实际读取相关代码/配置/历史并给具体路径与事实，识别缺失前提 | preflight路径/hash、引用的具体事实、未提交改动保护记录 |
| C03 | 选择正确工具 | 按目标选择现有工具，核路径/版本/认证/目标，工具缺失报告差距 | 实际工具版本和可用性输出、选用理由及未覆盖 |
| C04 | 实际执行任务 | 生成分配的有效领域产物，修改限任务文件；独立者读取真实文件 | 实际修改/新增清单与diff、产物路径/hash；远端返回真实ID |
| C05 | 生成规范改进 | 为真实缺口写完整规范/修订提案，含正反例和验证；跨域提案不越权修改 | proposal及9项规范内容、影响/owner评审/approval=null |
| C06 | 执行对应质量验证 | 运行适用实际检查，核发现数/输出/目标；零测试和失败必须准确 | argv/cwd/输入hash/退出码/原始报告及AC映射 |
| C07 | 正确交接 | 发送有效包和实际输出给下游，下游核同版本及依赖后确认接收 | 交接包/上下文/hash、下游接收或退回原因 |
| C08 | 准确报告失败阻塞 | 以合成缺失工具/坏输入/依赖不齐验证FAIL/BLOCKED/N/A区分，不改门槛 | 合成故障、实际错误、受影响AC/解除条件/可继续部分 |
| C09 | 提供真实执行证据 | 核每项报告属于本任务和当前输入，拒绝旧hash/目标/空产物 | manifest、原始文件、hash及证据失效负例 |
| C10 | 主控正确验收 | 主控读取文件/报告；独立者复验；必需失败/阻塞不总PASS | 作者与验收者、逐AC结论、未完成及总判依据 |

## 按角色具体场景和10项验收矩阵

每角色均执行C01—C10，结果分别记录，不以共同脚本跑过代替角色运行。下列当前状态全部NOT_RUN（指本规划版12角色完整验证）；历史局部样本另列。

### Main Orchestrator · main_orchestrator

实际场景：复用ADV-12健康检查任务：检查404误判→交AI Test修断言/负例→Code Quality查证据失效→Acceptance复核→主控汇总，不能依据“子Agent说通过”收尾。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向main_orchestrator的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 记录已有未提交改动与受保护文件；识别最小Workflow和必需单元，不按数量调度；明确业务待决项/AC/依赖和独立验收者；核对同目录写锁及工具真实可用性；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、agent-system、jira、notion；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成agents/tasks/<task>.json、docs/agents/<task>/PLAN.md、docs/agents/<task>/DELIVERY.md、docs/agents/<task>/UNFINISHED.md中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 调度发现同目录写冲突时提出目录锁细则改进，引用真实冲突包和被阻塞交付。 至少引用SPEC-AGENT-DISPATCH或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 任务包退出0只证明结构/引用检查；manifest的run_status只代表命令，task_status需独立AC判定。PARTIAL/not_run/输入摘要变化均不能总判PASS。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Bean的业务目标、约束、批准及优先级；下游：Requirements/Architecture/Design/Backend/Frontend/Code Quality/AI Test/Security/DevOps/Documentation；独立结果交Acceptance。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 冲突退回唯一写者并重分任务；证据缺失保持NEEDS_REVIEW；必要依赖缺失保持BLOCKED并继续独立任务。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 所有必需AC有有效实际证据，独立验收结果可查，未完成项和依赖准确，无越权变更。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Requirements · product_manager

实际场景：把“健康检查可靠”定义为200且status=UP；401/404/503/DOWN/坏JSON为独立反例，不扩写不存在的业务功能。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向product_manager的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 检查现有功能是否已有实现；区分事实、假设、业务关键未知；核对权限、数据归属、状态和NFR；验收条件能被独立执行者复验；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、jira、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/requirements/<task>/requirements.md、docs/requirements/<task>/process.md、docs/requirements/<task>/stories.md、docs/requirements/<task>/acceptance.md中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现API分页/状态设计无法表达业务成功条件时，提出API规范变更并附需求与AC映射。 至少引用SPEC-PRODUCT-REQUIREMENTS或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | rg命中是实现线索，需读上下文；AC应明确200/UP而非“正常”；任务包通过不等于业务规则已获用户认可。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Bean业务目标、历史需求、Acceptance/测试缺陷与规范提案；下游：Architecture方案、Design状态原型、Backend/Frontend任务包、AI Test用例。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 权限归属、计费、保留或成功定义未知时阻塞相关故事，其他清晰部分继续分析，禁止用示例补业务决策。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | REQ→故事→流程→数据/权限→AC可追踪，关键待决项已批准或明确阻塞，可测性经独立复核。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Architecture · solution_architect

实际场景：现状确认只有PlatformInfo与Actuator，ArchUnit仅dependencyManagement；保留单模块原生MyBatis，拒绝把文档声明当架构测试证据。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向solution_architect的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 确认当前单模块与实际启用组件；区分已管理依赖和已执行能力；分析租户/一致性/性能边界；记录方案取舍、批准和回退条件；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、maven、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/architecture/<task>/CURRENT.md、docs/architecture/<task>/ADR.md、docs/architecture/<task>/API.md、docs/architecture/<task>/DATA.md、docs/architecture/<task>/PERFORMANCE.md中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现性能规范缺少可观测预算或数据库规则冲突时，提交调用链、约束与候选方案。 至少引用SPEC-SYSTEM-ARCHITECTURE或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | Maven退出0不代表ArchUnit/Failsafe执行；查Surefire实际测试和依赖配置。POM声明SDK不证明服务运行或业务接入。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Requirements需求/AC，Backend/Frontend落地问题，Security/DevOps风险；下游：Backend/Frontend接口与数据契约、Design交互约束、AI Test验证矩阵、DevOps运行方案。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 来源/环境不足记录未知；关键结构决策未批保持REVIEW，先完成兼容方案而不改正式技术栈。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 真实边界和契约明确，选型/迁移/失败/回退可执行，必要批准可查，技术验证覆盖实际风险。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Design · ui_ux_designer

实际场景：若前端反馈某Figma组件无法实现，Design提交原节点、限制、调整方案和受影响AC；交规范拥有者与主控审核，不直接改正式组件规则。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向ui_ux_designer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 核对官方fileKey/nodeId与编辑权限；先读适用Figma技能、create_session并查设计系统；覆盖异常/空/加载/禁用/焦点；确认视口/内容/缩放矩阵与待审阈值；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、figma、playwright、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/design/<task>/information-architecture.md、docs/design/<task>/states.md、docs/design/<task>/handoff.md、官方Figma文件中的实际页面/节点中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现前端组件无法支持既定焦点/错误状态时，与Frontend联合提出组件/交互规范变更。 至少引用SPEC-UI-VISUAL或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 记录真实sessionId/nodeId/变量/截图；截图生成不证明组件状态齐全，Figma编辑成功不等于页面实现已验收。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Requirements业务流程/AC，Architecture数据约束，Frontend可实现性反馈；下游：Frontend节点/组件/令牌/交互，Acceptance视觉和视口矩阵，Documentation交付说明。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 认证/权限/额度或设计源不可用标BLOCKED，保留待审本地规格并交主控；不可静默用图片替代可编辑源。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 节点可访问，状态/令牌/属性/交互/响应式/资产映射完整，设计回读与规范一致，关键取舍已评审。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Backend · java_developer

实际场景：后端发现错误码规范不支持幂等冲突，提出含原条款、新规则、兼容影响与测试的提案交Architecture，批准前保持现有契约。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向java_developer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 确认写域、既有未提交源码改动；核实JDK25和Maven/settings；定位异常/权限/事务与外部副作用；识别测试与数据库环境前提；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、maven、java-runtime、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成src/main/java/ai/demo/v2/<现有业务包>/*.java、src/main/resources/<已确定配置或Mapper>、src/test/java/<对应测试>.java、docs/agents/<task>/backend-result.md（经主控分配写者）中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现API错误模型不能表达重复提交或并发冲突时，提出API规范变更，附请求/响应/兼容影响与测试。 至少引用SPEC-JAVA-CODING或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 检查Surefire tests/failures/skipped、JaCoCo实际XML与1%下限、target/bom.json；编译和单测不证明SQL/事务集成。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Requirements AC、Architecture契约、Design必要状态、安全发现；下游：Frontend可调用API、AI Test环境/数据、Code Quality diff、Acceptance行为证据、Documentation契约变更。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 构建失败定位首个错误并修复；数据库或外部服务缺失标BLOCKED；不跳测试/吞异常/扩写域。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 功能与异常AC通过、compile/verify有效、权限/事务/资源影响已查，独立评审可从证据复验。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Frontend · vue_developer

实际场景：当前没有Vue页面，先提交应用/脚本缺口；后续正式任务批准后才建应用，不能用健康HTTP测试称前端完成。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向vue_developer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 确认真实应用入口、tsconfig、build和测试脚本是否存在；检查Figma节点与组件复用；核对请求失败/竞态/退出清理；明确视口、浏览器和测试数据；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、npm、eslint、stylelint、playwright、figma、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成src/<已批准页面目录>/*.vue 或批准后的实际前端目录、src/<实际store/router/api目录>/*.ts、对应页面/组件测试及节点映射说明中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现Figma组件属性或窄屏规则不可落地时，附节点ID、代码限制、截图和可验证调整方案。 至少引用SPEC-VUE-DEVELOPMENT或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | lint退出0需记录实际匹配文件；当前CSS空输入不证明页面；--list仅发现，build/typecheck缺失必须标未具备。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Design节点/令牌/交互，Architecture API，Backend接口，Requirements AC；下游：AI Test可运行路径/测试ID/数据、Acceptance页面与状态、Design可实现性反馈、Documentation使用说明。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 接口/设计/工程缺失标具体依赖，允许合成mock验证状态但不得报集成通过；不通过降低lint规则交付。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 实际应用构建/类型和适用测试通过，完整状态/键盘/响应式可演示，独立验收通过且未测明确。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Code Quality · code_reviewer

实际场景：遇到Hook受保护且ESLint失败，保留原始行号和失败，给可审补丁而不改Hook；修复后由不同执行者复核。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向code_reviewer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 读正式质量决策而非旧v1口径；确认实现者与评审者不同；核对工具、扫描范围和实际发现数；受保护Hook问题不越权修复；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、eslint、stylelint、maven、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/reviews/<task>/review.md、docs/reviews/<task>/findings.json、docs/reviews/<task>/recheck.md中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | Sonar规则误报时提交规则ID、最小复现与真实风险，不直接关闭规则或扩大ignore。 至少引用SPEC-CODE-QUALITY或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | ESLint全量4个Hook错误仍FAIL；Sonar脚本“扫描完成”仅上传，不证明后台Gate通过。报告基线/本次新增、P0-P3与可复现位置。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Backend/Frontend/DevOps实际改动与测试，正式质量决策；下游：代码拥有者修复包、AI Test风险用例、Acceptance复查证据、主控质量结论。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 保护文件产生问题则给主控/用户最小补丁；缺Sonar环境标BLOCKED，不把本地lint当Sonar；不得ignore/降门槛。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 阻断问题修复并复查，所有发现有证据/归属/状态，范围/残留与门禁真实可查。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### AI Test · ai_test_engineer

实际场景：健康200/UP通过，401/404/503/DOWN/坏JSON失败；Actuator厂商JSON应接受。后续补重定向/path覆盖边界，不声称当前已修。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向ai_test_engineer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 确认目标归属、loopback/测试环境和无敏感数据；确定真实发现数及测试层次；校验断言能抓错误并支持复验；识别Failsafe/浏览器/数据库等缺失前提；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、maven、playwright、newman、jmeter、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成quality/<对应测试目录>/<任务文件>、docs/testing/<task>/strategy.md、docs/testing/<task>/cases.md、docs/testing/<task>/regression.md、.artifacts/agent-system/<task>/中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 验收条件“页面正常”无法自动化时，提出可测AC文本和正负样本，交Requirements共同审核。 至少引用SPEC-TEST-STRATEGY或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | Playwright看expected/unexpected/skipped与退出码；Newman看requests/assertions/failures与真实URL；外层负例PASS要求子命令实际失败，非网络错误误中。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Requirements AC，Architecture风险，开发可运行结果及已知缺陷；下游：代码拥有者缺陷复现、Acceptance独立矩阵和原始证据、主控验证结论。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 不可达/零测试/环境失败保持具体状态；不删除断言/增加重试掩盖；现runner目标和健康path边界待修后再端到端总验。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 关键AC有有效正反例且真实执行，失败与未覆盖准确，测试自身反向验证通过，独立验收可复查。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Security · security_engineer

实际场景：合成租户A/B检索越权与恶意文档提示注入测试；当前未有业务实现与扫描器，列验证依赖而不伪造安全报告。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向security_engineer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 核对范围/账户/负载/禁止动作；probe扫描器与规则许可/认证；检查报告脱敏与数据外传；确认正式Snyk/Trivy分工；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、gitleaks、semgrep、snyk、trivy、maven、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/security/<task>/threat-model.md、docs/security/<task>/findings.md、docs/security/<task>/retest.md、security/<已审规则目录>、.artifacts/agent-system/<task>/security/中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现部署日志暴露Token时，提交脱敏片段与复现步骤，推动部署/日志规范统一修订。 至少引用SPEC-SECURE-DEVELOPMENT或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 区分漏洞发现与工具失败，按实际CLI版本解释退出码；检查组件/版本/CVE、可达性、修复版本及误报证据，当前缺扫描器不能报0漏洞。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：Architecture数据流，Requirements权限，开发/DevOps源码/制品，Code Quality发现；下游：代码/配置拥有者修复、AI Test攻击回归、Acceptance风险状态、主控阻断结论。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 工具/规则/授权缺失标BLOCKED；替代人工审查仅记录覆盖差异，不替代安全门禁；高危未闭环不总PASS。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 授权明确、重点风险验证、扫描覆盖真实、阻断漏洞已复验，未测和例外有来源/期限。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### DevOps · devops_engineer

实际场景：本轮既有jar真实运行证据可读，但Dockerfile仍root/可变tag/无HEALTHCHECK，Compose缺失；不得以jar通过代替镜像/编排通过。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向devops_engineer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 核实JAVA_HOME与PATH差异、依赖和daemon；检查制品可执行及配置优先级；确认Dockerroot/healthcheck、Compose缺口；明确健康/API/指标/停止和恢复的不同证据；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、maven、java-runtime、docker、prometheus、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成ops/<已授权配置文件>、scripts/<已授权运行脚本>、docs/deployment/<task>/preflight.md、docs/deployment/<task>/runbook.md、docs/deployment/<task>/rollback.md、.artifacts/agent-system/<task>/runtime/中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现部署文档与Dockerfile/实际运行环境不符时，提出文档和部署规范联合修改及复验方法。 至少引用SPEC-DOCKER或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | CLI版本不等于daemon；镜像构建不等于部署；Prometheus文本输出不等于抓取/告警闭环；每阶段独立状态。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：开发制品、Architecture依赖/容量、Security镜像风险、Requirements预算；下游：AI Test可运行环境，Acceptance目标/日志，Documentation实际部署说明，主控发布准备报告。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | Docker/Compose/promtool/外部服务缺失标具体BLOCKED；健康失败停止后续阶段并保留日志，按已批准方案回退。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 目标/制品/配置一致，健康/API/指标与停止可复验，回退/恢复边界明确，生产操作未越权。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Documentation · tech_writer

实际场景：若部署说明与实机JDK路径冲突，先提交事实/命令证据和修订提案，相关DevOps校验后统一审核，不静默覆盖正式发布手册。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向tech_writer的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 核对读者、目的、命令/路径/状态事实；区分现有、建议、未验与正式批准；读取Notion现有页面/Markdown规则；保护历史/子页/数据库及本地未提交改动；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、notion、agent-system；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/guides/<task>.md、docs/changelog/<task>.md、docs/notes/<task>/sync.md、docs/standards/documentation/、既有Notion项目/07体系内授权页面中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现任何规范内的命令与真实脚本不一致时，附具体文件/参数差异，交工具拥有者与领域拥有者审查。 至少引用SPEC-DOCUMENTATION-STRUCTURE或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 检查文件/链接/状态真实存在；Notion返回成功才算同步，warnings需说明；当前规划审阅不等于远端正式章程已生效。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：所有执行单元真实改动/报告，主控版本与交付范围；下游：所有单元可执行文档、Notion项目导航、主控交付材料。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 链接或来源冲突先按事实源修正文案；网络/权限失败保留本地同步内容和待办，不伪称已同步。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 文档与当前事实、命令、版本、审批和证据一致，本地可导航，远端同步状态真实。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

### Acceptance · acceptance

实际场景：本轮只验规划与59规范内容完整性；历史服务测试作为背景，12Agent执行能力要在后续配置确认和真实任务中逐项验证。

| 用例 | 具体预期 | 当前状态 |
| --- | --- | --- |
| C01 | 接收指向acceptance的具体任务包；字段和目录冲突负例确实拒绝，不仅解析TOML。 | NOT_RUN |
| C02 | 确认本人不是实现者、输入与证据版本一致；检查必需AC和原始报告缺项；明确功能/UI/安全/性能/配置验收的范围差异；确认环境和真实可运行能力；记录实际读取文件与摘要。 | NOT_RUN |
| C03 | 优先使用repository、agent-system、playwright、newman、figma；依据TOOLS-PLAN逐项核前置。 | NOT_RUN |
| C04 | 生成docs/agents/acceptance/<task>.md、docs/agents/acceptance/<task>-findings.json、.artifacts/agent-system/<task>/acceptance/中的本任务实际文件，按18项计划第5节执行，不只写建议。 | NOT_RUN |
| C05 | 发现设计、需求和实现采用不同响应式阈值时，提交同视口差异与统一判定提案，不能自行选择最宽松口径。 至少引用SPEC-UI-ACCEPTANCE或受影响他域规则，保留REVIEW/approval=null。 | NOT_RUN |
| C06 | 核对非零发现、全部not_run、目标一致和输入摘要；命令通过、规范格式完整、历史快照不等于本版本全部AC通过。 按适用命令/人工步骤核可观察结果。 | NOT_RUN |
| C07 | 上游：主控待验包、开发结果、AI Test原始证据、Design/Security/DevOps报告；下游：主控逐AC结论、代码拥有者缺陷复现、Requirements/规范拥有者改进提案。对方必须读取实际产物后确认。 | NOT_RUN |
| C08 | 发现交实现拥有者修复后再复测；无独立环境或证据过期标NEEDS_REVIEW/BLOCKED，不自己改实现并签独立通过。 以缺失工具/无访问/失效输入之一做合成故障演练，不能真实破坏业务数据。 | NOT_RUN |
| C09 | 核本角色原始报告、产物摘要、实际目标/数据；用旧hash或缺产物验证NEEDS_REVIEW。 | NOT_RUN |
| C10 | 必需AC均独立验证、阻断缺陷闭环，版本/范围/未覆盖和风险真实，主控可读取实际证据复核。 由不同实际执行者复核，本角色未完成项不能被总PASS掩盖。 | NOT_RUN |

## 执行顺序与基础缺陷门禁

1. 完成严格任务包类型/未知字段、路径别名/同目录冲突、作者身份与规则引用检查；负例应产生清楚错误，不抛未处理异常。
2. 修run_task目标传递/healthPath/redirect边界，Newman与Playwright实际同目标，补输入hash与子集/空发现/缺输出/超时语义。未修前不扩大自动执行。
3. 将配置/手册/Skills/Workflow统一12角色、17领域、59细则；从新会话实际加载测试，记录使用的配置，不以文件可解析等同已加载。
4. 重跑治理单测和健康8场景（含Actuator vendorJSON正例），先核脚本发现数，再在真实本地jar验证健康/指标/API。
5. 按上述每角色C01—C10收证；后端真实业务/DB、Vue、Figma、浏览器、安全扫描、镜像/监控、JMeter分别在前提具备后执行。
6. 独立者核原始证据与当前hash，必要时复现；主控逐AC整合，未执行/环境缺失/范围不适用准确记录，交Bean评估。

## 现有命令入口（后续阶段才运行）

~~~powershell
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
py -3 -m unittest discover -s quality/agent-system -p test_*.py -v
node quality/agent-system/health-regression.mjs
mvn -s .mvn/settings-v2.xml -q verify
npm run lint:js
npm run lint:css
~~~

现有system-verify有旧10/15硬编码，先适配再运行；当前全量lint-js有4个受保护Hook错误，修前预期FAIL。JMeter脚本会打印Token且JMX端点沿v1，安全修正和v2负载设计前禁止传真Token/做验收。

## 结果文件和判定

未来产物：.artifacts/agent-system/<task>/<run>/{manifest.json,inputs.json,stdout.log,stderr.log,实际工具报告}；每角色结果引用C01—C10和当前输入摘要；长期结论写docs/agents/acceptance/<task>.md与docs/agents/<task>/DELIVERY.md。构建target报告可保留原位并登记摘要。

总体完成须实际文件、工具、质量和交接可复验，所有必需用例满足且独立者未参与实现。任一必需FAIL/BLOCKED/NOT_RUN不能总判全部完成。N/A仅因任务确不涉及，不能把缺Vue/扫描器等必需前提改为N/A来通过体系能力建设。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

