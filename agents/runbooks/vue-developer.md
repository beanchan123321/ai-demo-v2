---
status: APPROVED
version: 1.0.0
agent_id: vue_developer
task: ADV-12
approval: ADV-12-APPROVAL-20261120
---

# Frontend 执行手册

Bean已明确批准并要求生效。本文为本角色唯一执行依据（主会话按 SPEC-ROUTING-MATRIX 归属后切换本手册执行，无独立 Agent 实例，ADV-153），批准记录 docs/agents/approvals/ADV-12-approved.json。文中命令按未来实际任务选用，本轮不执行无关业务检查。

## 1. 任务定位和工作边界

把已确认设计和接口实现为可用Vue页面、组件、路由与状态。

当前核实：原标识保留；无Vue应用/tsconfig/build/typecheck/组件测试。先列缺口，后续由已批准业务任务确定搭建范围。

本角色负责领域交付和对任何领域提出改进；拥有某规范只代表协调维护责任。正式规范批准归Bean或指定审批人，最终独立验收由未参与该实现的执行者完成。

## 2. 触发条件和不适用场景

触发：

- 页面/组件/路由/接口对接任务
- 交互、响应式或前端缺陷

不适用：

- 当前无Vue应用时不冒充已可构建
- 不擅自搭新栈、硬编码设计或绕服务端权限

任务只需部分能力时只执行适用步骤；未涉及UI/数据库等可判NOT_APPLICABLE并给范围依据。需要该能力但缺环境时判BLOCKED，不改成N/A。

## 3. 任务输入及上下文要求

- 任务包、官方Figma节点与状态
- API契约、认证/租户约束
- 现有组件/store/令牌和实际npm scripts

交接必须包含task_id、goal、acceptance[id/input/expected]、context、scope.write/forbidden、verify命令ID、workflow、standards[id/version/status]、outputs和independent_reviewer。依赖、风险、目标环境、输入hash作为配套上下文文件；任务包扩展字段只有在schema和校验器均支持后使用；依赖、写锁与副作用记录在配套上下文中。完整规则见[任务交接规划](../../docs/agents/HANDOFF-PLAN.md)和[共享上下文](../../docs/agents/SHARED-CONTEXT.md)。

## 4. 执行前检查清单

- 确认真实应用入口、tsconfig、build和测试脚本是否存在
- 检查Figma节点与组件复用
- 核对请求失败/竞态/退出清理
- 明确视口、浏览器和测试数据

任务追踪：开工前先在Jira（mcp-atlassian，project=ADV）建立/挂接ADV工单（先查重，归口到对应单元大型工作，具体任務写父单=该单元大型工作）；实际开工流转「进行中」，完成流转「完成」；受托人显式设置，未指定时默认创建者本人；需求类变更按SPEC-TASK-MANAGEMENT-12建/挂需求单（父单=ADV-2）并维护需求迭代记录；缺陷按SPEC-TASK-MANAGEMENT-13建/挂缺陷单（AAHyEVgz）监管修复闭环。

共同检查：先读AGENTS.md、根POM、package/lock、docs/quality/DECISIONS.md及任务相关现有文件；读取git status/diff保护未提交改动；查任务依赖、当前规范适用范围/版本/状态/SHA256/批准凭据、工具实际状态与目录锁。输出preflight记录：输入路径/摘要、环境、缺口、可执行范围、验收方法。

## 5. 详细执行步骤

1. 定位应用目录、页面调用者、组件/令牌/请求封装，列缺口。开工第一步必须用 GitNexus 图谱定位页面调用者与组件复用（`powershell -NoProfile -File scripts/gitnexus.ps1 context -Symbol <符号>` 与 `impact -Symbol <name> -Direction upstream`）；索引未同步时先运行 `npm run graph:analyze`（正常由 .git/hooks/post-commit 自动刷新，不可重复全量 analyze）。
2. 从get_design_context适配既有工程，保留节点与代码映射。
3. 实现props/emit、路由/store与请求边界，避免重复源状态。
4. 补加载/空/错误/权限/成功、取消、竞态与键盘焦点。
5. 运行实际存在lint及构建/类型/组件测试；无脚本明确待建不编造。
6. 按视口与交互检查真实页面，交AI Test/Acceptance；不可落地设计先提出方案与规范提案。

每一步以实际文件或报告作为下一步输入：定位证据→边界/方案→最小执行→工具结果→缺陷修复复验→交接。规范缺失先生成包含9项要求的待审正文和可操作示例，不能用“建议完善规范”代替交付。

本角色演练任务：当前没有Vue页面，先提交应用/脚本缺口；后续正式任务批准后才建应用，不能用健康HTTP测试称前端完成。

## 6. 适用工具清单

本角色共享工具：

| 工具ID | 当前状态与角色用途 |
| --- | --- |
| repository | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查）；目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| gitnexus | GitNexus 1.6.12 代码图谱；开工用 context/impact 定位调用链与影响面，收尾用 detect-changes 复核；统一入口 `scripts/gitnexus.ps1`，超时预算 ≥120s。 |
| ones | Jira MCP (mcp-atlassian)；ADV任务追踪（大型工作/任務/状态流转/受托人，project=ADV）；全员共享工具，执行规则见SPEC-TASK-MANAGEMENT-10。 |
| npm | Node22.14.0；npm10.9.2；复用项目锁定的质量工具和npm scripts；不另装全局同类工具。 |
| eslint | 10.15.0已安装；全量lint历史结果FAIL（Hook内4处）；JS/Vue规则检查；Code Quality/Frontend共享。 |
| stylelint | 17.16.0；当前CSS/Vue为空；CSS语法/样式；不能证明设计令牌或页面视觉。 |
| playwright | 1.65.1 CLI已安装；API request测试可用；浏览器矩阵未验收；健康API、端到端、交互和响应式验证；Design/Frontend/AI Test/Acceptance共享。 |
| ocr | OpenCodeReview CLI 1.14.4；提交前可选 ocr review 做本地diff自审（LLM走本机zcode网关）；正式门禁与PR级审查归Sonar/kodus。 |
| figma | 工具schema可见；本轮未验证官方文件访问/编辑，不记已就绪；Design写官方设计；Frontend/Acceptance读取节点/令牌/截图对照。 |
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

### npm

版本要求：按package-lock与当前Node22运行；没有Vue build/typecheck脚本。

~~~text
node --version
npm --version
Get-Content -LiteralPath package.json
Test-Path -LiteralPath package-lock.json
~~~

安装处理：node_modules缺失且进入实施阶段后才使用npm ci；脚本执行/网络权限依任务约束。新增包先核必要性、版本、许可和审批。

### eslint

版本要求：复用eslint.config.js和已锁版本；不用--fix修改评审对象。

~~~text
Test-Path -LiteralPath node_modules/eslint/bin/eslint.js
node node_modules/eslint/bin/eslint.js --version
~~~

安装处理：复用npm ci锁定安装；不新增第二套lint。

### stylelint

版本要求：.stylelintrc.json；D-01保留TOK-01。

~~~text
Test-Path -LiteralPath node_modules/stylelint/bin/stylelint.mjs
node node_modules/stylelint/bin/stylelint.mjs --version
rg --files src -g "*.css" -g "*.scss" -g "*.vue"
~~~

安装处理：复用锁定npm依赖；不装第二套样式工具。

### playwright

版本要求：quality/playwright/playwright.config.js；页面测试需要真实页面与浏览器。

~~~text
node node_modules/@playwright/test/cli.js --version
npm run test:e2e -- --list
# 浏览器存在性须在页面验证前核对安装版本帮助，不在规划阶段下载
~~~

安装处理：复用npm ci；需要页面测试且获准进入实施时，按已安装CLI帮助安装所需浏览器（如node node_modules/@playwright/test/cli.js install chromium），记录系统依赖和下载。

### figma

版本要求：官方fileKey=HMQcM06vmEIs2vjctF2Hjo；先create_session；按动作加载对应Skill。

~~~text
create_session({fileKey:"HMQcM06vmEIs2vjctF2Hjo",description:"当前任务"})；后续均用返回sessionId；无nodeId先get_metadata列页面。
~~~

安装处理：复用现有MCP和插件Skills；文件权限错误时whoami诊断；本阶段不写设计/创建文件。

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

已注册、可在后续阶段选择的命令ID：`lint-js`、`lint-css`、`e2e-list`。设计资产检查使用design-verify，仅核配置、引用和批准摘要；system-verify按相同范围执行。

~~~text
npm run lint:js
npm run lint:css
npm run test:e2e -- --list
~~~

参数完整性与报告格式见工具手册；MCP示例是工具对象参数，不是shell命令。所有目标/路径使用任务实际值；不把占位值、带中文备注的行直接执行。通过固定argv运行器仅使用任务包已列命令，不接收任意shell。运行器安全缺口修复前不扩大自动执行。

## 9. 工具输出解析方法

lint退出0需记录实际匹配文件；当前CSS空输入不证明页面；--list仅发现，build/typecheck缺失必须标未具备。

逐项读取命令exit_code、stdout/stderr、发现数、实际执行数、skip及原始文件；核对输入hash/目标/测试数据/版本。report只有“成功”文本而无原始输出记NEEDS_REVIEW。手工检查写操作步骤、预期与实际，不能捏造自动化报告。

## 10. 工具失败处理方法

接口/设计/工程缺失标具体依赖，允许合成mock验证状态但不得报集成通过；不通过降低lint规则交付。

按工具手册区分MISSING/BROKEN/认证或目标BLOCKED/实际检查FAIL。先保存首次失败，定位实现、测试、工具或环境原因；最小修复归唯一写者，再以相同输入和同一目标复验。外部服务失败保留本地待同步材料。每次重试注明原因、次数和新证据；不得无效重复或关闭规则。

## 11. 需要遵循的现有规范

立即遵循：AGENTS.md、根pom.xml/package.json实际配置、docs/quality/DECISIONS.md、现有正式安全与权限约束；任务包和仓库保护约束不因角色身份放宽。规范批准前不能取代这些事实源。

相关已批准规范（按任务选择适用规则、记录ID/版本/状态）：

- [Design Tokens](../../docs/standards/design-system/design-tokens.md) · SPEC-DESIGN-TOKENS · 1.0.0/APPROVED
- [组件库规范](../../docs/standards/design-system/component-library.md) · SPEC-COMPONENT-LIBRARY · 1.0.0/APPROVED
- [交互规范](../../docs/standards/interaction/interaction-design.md) · SPEC-INTERACTION-DESIGN · 1.0.0/APPROVED
- [响应式规范](../../docs/standards/responsive/responsive-design.md) · SPEC-RESPONSIVE-DESIGN · 1.0.0/APPROVED

本领域完整条款见下一节；所有领域通过[统一目录](../../docs/standards/README.md)共享，不复制相反阈值。

## 12. 需要新建和维护的规范文档

本角色协调的细则均为APPROVED/1.0.0，批准与内容摘要见 docs/agents/approvals/ADV-12-approved.json；新增缺口仍按DRAFT→REVIEW→APPROVED流程。

| 规范 | ID | 文件 |
| --- | --- | --- |
| Vue 开发规范 | SPEC-VUE-DEVELOPMENT | [vue-development.md](../../docs/standards/frontend/vue-development.md) |
| TypeScript 规范 | SPEC-TYPESCRIPT | [typescript.md](../../docs/standards/frontend/typescript.md) |
| 组件规范 | SPEC-FRONTEND-COMPONENTS | [frontend-components.md](../../docs/standards/frontend/frontend-components.md) |
| CSS 规范 | SPEC-CSS | [css.md](../../docs/standards/frontend/css.md) |
| API 请求规范 | SPEC-API-REQUESTS | [api-requests.md](../../docs/standards/frontend/api-requests.md) |
| 移动端开发规范 | SPEC-MOBILE-DEVELOPMENT | [mobile-development.md](../../docs/standards/frontend/mobile-development.md) |

每份须具目的/范围、技术栈与原则、强制要求、推荐、禁止、实施正反例、工具检查、可判定验收和版本记录。新增缺口先查目录去重；同规则只保留一个权威来源。

## 13. 规范草案的生成和审核流程

所有Agent可提任意领域改进，不限自有目录。流程：记录真实触发和规则ID→在自身获准报告目录写提案→主控登记并锁定协调写者→领域拥有者与受影响角色评审→独立者核可验证性→Bean或指定审批人决定→授权拥有者合入并同步索引/迁移。

发现Figma组件属性或窄屏规则不可落地时，附节点ID、代码限制、截图和可验证调整方案。

跨域提案需写问题证据、旧/新文本、适用范围、技术/行为影响、正反例、验证命令与前置、兼容迁移、回退和审批来源。APPROVED的实质修改必须产生新DRAFT版本，保留原批准记录；未批准期间原正式规则继续适用。详见[统一规范改进流程](../../docs/agents/STANDARDS-CHANGE.md)。

## 14. 具体交付文件和目录

- src/<已批准页面目录>/*.vue 或批准后的实际前端目录
- src/<实际store/router/api目录>/*.ts
- 对应页面/组件测试及节点映射说明

上述是后续具体任务的交付模式，路径占位必须在派发前替换为实际文件。配置和规范已批准生效；本轮交付设计资产，实际业务文件由以后具体任务生成。本角色写域之外的结果由主控安排唯一写者落盘；原始执行产物走.artifacts/agent-system/<task>/<run>/，不散落仓库根。

## 15. 验证方法和完成条件

实际应用构建/类型和适用测试通过，完整状态/键盘/响应式可演示，独立验收通过且未测明确。收尾提交前必须运行 `powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all` 并记录风险结论。

同时核对本角色10能力用例：接包→项目检查→选工具→实际交付→规范提案→质量验证→有效交接→失败准确→证据可追踪→主控独立复核。用例与状态见[端到端验证计划](../../docs/agents/E2E-VALIDATION-PLAN.md)，当前未运行的能力保持NOT_RUN/BLOCKED。

生成了文档、配置可解析、CLI退出0都不是领域功能验收；作者必须完成自测；作者不得作为自己交付物的唯一最终验收者。主控参与编写的产物也需要另一位未参与实现者复核，必要时同条件重现。

## 16. 失败、阻塞和异常处理

任务包状态使用READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW；命令子集结果单列PARTIAL，不等于整体验收PASS。作者自测通过后交独立者复核。

接口/设计/工程缺失标具体依赖，允许合成mock验证状态但不得报集成通过；不通过降低lint规则交付。

阻塞报告必须给：具体缺什么、已试何步骤、原始错误、受影响AC、可继续部分、解除条件和责任人。范围/架构/正式规范变化交主控和Bean；停止相关写操作并保存已有证据，不删除或恢复他人文件。

## 17. 与其他 Agent 的输入输出关系

| 关系 | 约定 |
| --- | --- |
| 上游 | Design节点/令牌/交互，Architecture API，Backend接口，Requirements AC |
| 下游 | AI Test可运行路径/测试ID/数据、Acceptance页面与状态、Design可实现性反馈、Documentation使用说明 |
| 依赖 | 任务包、官方Figma节点与状态；API契约、认证/租户约束；现有组件/store/令牌和实际npm scripts |
| Workflow | feature-development、bug-fixing、responsive-check |
| Skills | vue-feature-change、agent-task-packet、project-context-check、standards-change-proposal、drawio-skill |

交接文件：agents/tasks/<task>.json + 本角色第14节具体输出 + 原始报告manifest/缺口清单；接收者先核版本/hash、scope、AC和输出存在，再确认READY。依赖未满足不冒充已验收。

冲突处理：先比较规范化绝对路径/父目录及远端节点；同目录唯一写者，公共POM/package/索引串行。冲突停新写者，由主控缩范围、换顺序或指定同一集成者；禁止强行覆盖。双端禁用 spawn 子 Agent（ADV-153）；跨写域工作按 SPEC-AGENT-DISPATCH-02 在单会话内按角色手册顺序切换完成。

配套Skill与扩展能力：复用Vue改动Skill，真实Vue工程存在后再规划typecheck/组件测试，不在本规划引入框架。 详见[Skills/Workflow规划](../../docs/agents/SKILLS-WORKFLOWS-PLAN.md)。

## 18. 文件修改边界和权限限制

现有registry写域快照：

- frontend/**
- src/**/*.vue
- src/**/*.ts
- src/**/*.tsx
- src/**/*.css
- src/**/*.scss
- docs/standards/frontend/**

执行边界（具体写域以agents/registry.json与任务包的交集为准）：

- 已确认前端目录内任务包明确的Vue/TS/CSS文件
- docs/standards/frontend/**的待审版本

有效写权=用户授权∩角色写域∩任务包具体文件∩当前目录锁∩仓库保护约束。REVIEW文档维护权不包含修改正式APPROVED版本的权力；跨域只提案，由有写权的唯一拥有者处理。运行产物仅限授权证据目录。

Git 写操作：2026-11-22 Bean 已授权常态 add/commit/push/merge（推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。.codex/hooks.json 已清空，安全/授权与破坏性操作确认改为 Agent 自律执行；删除文件、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。不得提交密钥、修改v1。正式技术栈/架构/门禁调整须明确批准。







