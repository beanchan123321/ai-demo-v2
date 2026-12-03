---
id: SPEC-TASK-MANAGEMENT
status: APPROVED
content_status: COMPLETE
version: 1.8.0
owner: main_orchestrator
---

# 任务管理规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

任务标识、范围、AC、状态、变更和跟踪。触发：新任务、需求变化、阻塞或交接。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。2026-11-21起按SPEC-TASK-MANAGEMENT-10执行全员任务追踪义务，2026-11-22迁移后为Jira / Notion-first，13个执行单元与主控一致执行；2026-11-23起按SPEC-TASK-MANAGEMENT-12/13把需求单与缺陷单纳入全流程Jira / Notion监管；2026-12-03起按SPEC-TASK-MANAGEMENT-14执行Phase 0硬门禁（ADV-157），并按SPEC-TASK-MANAGEMENT-15强制Epic → Story → 执行Task层级绑定（ADV-161）。

输入：用户指令、Jira / Notion ADV历史、实际项目文件和规范索引。

输出：任务包、任务状态与AC结果映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TASK-MANAGEMENT-01 | MUST | 先搜索ADV避免重复，再建立/更新任务；离线本地任务保留LOCAL号及同步待办。 | 任务有可打开的ADV链接或明确离线原因。 |
| SPEC-TASK-MANAGEMENT-02 | MUST | 任务包用schema_version=2，from/to不同，goal是可观察结果。 | task_packet校验通过；未知字段和无效结构应失败。 |
| SPEC-TASK-MANAGEMENT-03 | MUST | 每个AC含id/input/expected；预期不能是“正常”“完善”等不可判定词。 | 测试者可据AC写断言，正常/异常边界有对应项。 |
| SPEC-TASK-MANAGEMENT-04 | MUST | scope列具体文件，outputs落scope，context必须真实存在；保护文件不因任务包放权。 | 路径/所有权/上下文/outputs交叉校验。 |
| SPEC-TASK-MANAGEMENT-05 | MUST | 记录适用标准id/version/status，未批准标准写实际正式规则及使用理由。 | 旧版本或伪APPROVED引用被拒绝。 |
| SPEC-TASK-MANAGEMENT-06 | MUST | READY→RUNNING→NEEDS_REVIEW→PASS；失败可FAIL/BLOCKED，不适用要有依据。 | RUNNING不等于通过，必需FAIL/BLOCKED不能总体PASS。 |
| SPEC-TASK-MANAGEMENT-07 | MUST | 范围变化保留前版本、差异、AC影响和批准来源；不得静默扩大写域。 | 变更后重新校验与通知依赖者。 |
| SPEC-TASK-MANAGEMENT-08 | MUST | 任务记录未完成、风险、负责人和下一行动；Git写须有明确用户授权并满足机器策略，不以提交作为自动验收条件。 | 交付包能区分文件完成、命令完成、独立验收和待用户动作。 |
| SPEC-TASK-MANAGEMENT-09 | MUST | 创建或更新ADV工单时必须显式设置受托人；用户未明确指定执行人时默认指派给当前创建者（Bean账号），不得留空或依赖系统自动规则。 | 新建/更新工单的追踪记录中assignee为非空具体账号，与用户指令或默认规则一致。 |
| SPEC-TASK-MANAGEMENT-10 | MUST | 所有执行单元与主控一致执行Jira / Notion-first：接包后开工前先搜索ADV查重，建立/挂接大型工作与任务并写明父单；实际开工流转「进行中」，完成流转「完成」；ADV工单key写入任务包或交付记录。长任务（预估跨多会话或上下文压缩风险高）必须在开工时列任务清单/执行计划并登记Jira工单评论（或关联需求单），上下文压缩或交接时以Jira清单为准续作并同步勾选进度。Jira / Notion不可用时保留LOCAL号与同步待办，不编造工单号。 | 任务包/交付记录含真实ADV工单key与状态流转记录；无单开工视为违规；离线例外有LOCAL号与同步待办。 |
| SPEC-TASK-MANAGEMENT-11 | MUST | 建单或挂接前必须先做单元路由检查：先定位执行单元的归口大型工作（Jira / Notion 项目内与本单元同名的「<unit_id> · 单元大型工作」，如 main_orchestrator→ADV-1、tech_writer→ADV-11），再执行查重、建任务、设显式受托人；不得为已在归口大型工作管辖的工作新建重复大型工作；归口缺失或歧义时报告主控裁决，不自行另建。 | 新任务 parent 为该单元归口大型工作 key；任务包/交付记录含路由检查证据（归口单 key、查重结果、受托人）。 |
| SPEC-TASK-MANAGEMENT-12 | MUST | 需求类变更（新增/修改需求、验收标准或范围变化）必须建/挂Jira / Notion需求单（类型需求WQ4M52L8，父单=ADV-2需求归口，受托人显式，默认创建者本人），并维护需求迭代记录docs/requirements/iterations/<task>/iteration.md；迭代记录与需求单key互相引用，记录变更原因、影响范围、AC变化与批准来源。 | 需求单key可打开且parent=ADV-2；迭代记录文件存在且含需求单key；无需求单开工视为违规。 |
| SPEC-TASK-MANAGEMENT-13 | MUST | 测试/评审/验收验出的bug必须建/挂Jira / Notion缺陷单（类型缺陷AAHyEVgz，受托人=修复归属单元账号，父单=对应单元大型工作）监管修复闭环：开工流转「修复中/进行中」，修复完成待回归说明证据，复验通过流转「完成」；禁止只用口头或文档记录bug。 | 缺陷单key可打开、受托人与修复归属一致；状态流转记录与回归证据对应；复验通过前缺陷单不流转完成。 |
| SPEC-TASK-MANAGEMENT-14 | MUST | Phase 0 硬门禁：任务包 `scope.write` 命中业务写域（`api/**`、`common/**`、`gateway/**`、`web/**`、`ops/**`）或声明 `cross_role: true` 时，修改业务代码前必须写入 `phase0`：Jira 路径使用真实 `ADV-<正整数>`，`status=IN_PROGRESS`，`assignee` 非空，`verification` 同时含 `who_am_i` 与 `jql`，并记录 `parent_key` 与 `duplicate_check`；Jira 不可达时仅允许 `LOCAL-<YYYYMMDD>-<SLUG>` 且 `verification` 含 `jira_unreachable`、`sync_todo` 非空。缺失、伪造、非进行中或空受托人一律拒绝；纯治理/文档/Schema/Hook 修改不得误拦截。 | `task_packet.py` 对业务写域缺 `phase0` 返回非0；`.codex/hooks/phase0_guard.mjs` 对业务路径无有效证据返回 deny；正负向测试覆盖 ADV/LOCAL/伪造/非进行中/空受托人。 |
| SPEC-TASK-MANAGEMENT-15 | MUST | Phase 0 层级绑定：业务写域或跨角色变更开工前必须先定位大型工作Epic（JQL `project = ADV AND issuetype = Epic`，按归属模块/执行单元匹配，需求类默认对齐需求归口Epic或对应业务Epic），确无匹配先建Epic或暂停询问用户；需求/特性/跨写域重构须在`epic_key`下建/挂`Story`（parent=epic_key），再按写域拆分执行`Task`/`Sub-task`（parent=story_key）；纯技术/单写域小任务可直接建`Task`（parent=epic_key），`story_key`可空但`epic_key`与`task_key`必填；`task_key`不得等于`epic_key`或`story_key`。开工前把当前`task_key`（及`story_key`）流转进行中并写入`agents/tasks/.active-task.json`（epic_key/story_key/task_key/status="In Progress"）；每完成一个写域任务先回写证据并流转Done再切换下一个`task_key`，全部完成后流转`story_key`至Done并清理`.active-task.json`。 | `task_packet.py`与`.codex/hooks/phase0_guard.mjs`拒绝缺`epic_key`/`task_key`、`task_key=epic_key`或`task_key=story_key`、active指针缺失/状态非进行中/层级不一致；Node与Python正负向测试覆盖孤立Story、纯技术Epic+Task、三级合法与LOCAL兜底。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对现状与追踪记录，形成可执行范围和AC。
3. 生成任务包/状态并校验，执行过程中更新证据与阻塞。
4. 逐AC复核结果，独立签署后更新ADV，未完成保持显式状态。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

关键输入缺失用BLOCKED；外部追踪不可用先本地落包并保留LOCAL号与同步待办，不编造工单号/状态。无ADV单据直接开工、交付后补假单据、只在本地记录不建单均违反SPEC-TASK-MANAGEMENT-10；工单key缺失或不可打开的交付按NEEDS_REVIEW处理。受托人必须显式可追踪：无明确指派时按SPEC-TASK-MANAGEMENT-09默认当前创建者，不允许无主工单。业务写域缺 `phase0`、伪造 `ADV-xxx`、工单未流转 `IN_PROGRESS` 或受托人为空，违反SPEC-TASK-MANAGEMENT-14；`LOCAL-` 兜底必须保留 `sync_todo`，Jira 恢复后补建真实 ADV 并回填。只建孤立 Story 就开工、`task_key` 与 `story_key` 或 `epic_key` 相同、缺少 `epic_key` 绑定、`agents/tasks/.active-task.json` 缺失或与任务包层级不一致，违反SPEC-TASK-MANAGEMENT-15；不得把 Story 直接当执行任务糊弄过关。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

ADV-12-HEALTH的AC指定200/UP成功、401/404失败，并列出实际smoke文件和回归命令。

业务写域任务包在 `phase0` 中记录 `provider=jira`、`epic_key=ADV-74`、`story_key=ADV-160`、`task_key=ADV-161`、`status=IN_PROGRESS`、`assignee=beanchan`、`verification=["who_am_i","jql"]`、`duplicate_check=NO_DUPLICATE`，并在 `agents/tasks/.active-task.json` 写入同一 `epic_key/story_key/task_key` 与 `status="In Progress"`，Hook 对 `api/**` 修改放行；纯技术单写域任务可省略 `story_key`（`epic_key`+`task_key` 必填）。Jira 不可达时改用 `LOCAL-20261203-EXAMPLE`，`verification=["jira_unreachable"]` 且 `sync_todo` 写明补建计划。

### 异常或反例

一项“完成知识平台所有能力”任务没有文件范围或AC，或者将失败任务改成完成以满足计划；创建ADV工单时不设置受托人留空，或以“之后再指派”为由交付无主单据，违反SPEC-TASK-MANAGEMENT-09。执行单元接到任务后不建/不挂ADV单据就修改交付文件，或交付记录里写了一个Jira / Notion查不到的工单号，违反SPEC-TASK-MANAGEMENT-10。任务包写入 `api/**` 却没有 `phase0`，或用 `ADV-0`、`ADV-abc` 等伪造单号，或 `status=DONE`、`assignee=""` 仍尝试改业务代码，违反SPEC-TASK-MANAGEMENT-14。只建一个 Story 就写 `phase0`（`task_key` 等于 `story_key` 或 `epic_key`）、跳过 Epic 直接建孤立任务、或 `.active-task.json` 指向另一个任务，违反SPEC-TASK-MANAGEMENT-15。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：ID唯一、上下文有效、写域和命令合法；每条AC有状态、证据和独立复核，未决项可追踪。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

1.8.0 · 2026-12-03 · APPROVED · Bean 明确指令「升级 Phase 0 Jira 门禁，强制大型工作(Epic) → Story → 执行任务(Task/Sub-task) 层级绑定」（ADV-161）；新增 SPEC-TASK-MANAGEMENT-15，禁止只建 Story 不建执行任务，要求定位/新建 Epic、按写域拆分执行 Task、维护 `agents/tasks/.active-task.json` 并按执行任务流转状态；Hook、Schema、校验器与正负向测试同步。

1.7.0 · 2026-12-03 · APPROVED · Bean 明确指令「固化 Phase 0 Jira 任务前置门禁（规范 + Schema + Hook 硬拦截）」（ADV-157）；新增 SPEC-TASK-MANAGEMENT-14，业务写域/跨角色变更须先完成 Jira 验权、JQL 查重、建单绑单并流转进行中，`LOCAL-` 兜底须保留同步待办。

1.6.0 · 2026-11-28 · APPROVED · Bean 明确指令「长任务列任务计划登记Jira，天天都忘记，要成为规则」（ADV-141）；SPEC-TASK-MANAGEMENT-10 扩展长任务清单登记义务（上下文压缩/交接以Jira清单为准）。

1.5.0 · 2026-11-23 · APPROVED · Bean明确指令需求与缺陷全流程Jira / Notion监管（LOCAL-20261123-Jira / Notion-FIGMA）：需求类变更建/挂需求单并维护需求迭代记录（TM-12），验出bug建/挂缺陷单监管修复闭环（TM-13）。1.4.0 · 2026-11-22 · APPROVED · Bean指令项目管理与Wiki迁移至Jira / Notion（ADV-14）：任务追踪/受托人/单元归口路由检查改Jira / Notion-first（projectID ADV，单元归口大型工作ADV-1~13），Jira / Notion不可用仍保留LOCAL号与同步待办。1.3.0 · 2026-11-22 · APPROVED · Bean明确指令建单先检查（ADV-12-APPROVAL-20261122-TM11）：「为什么这些jira没有创建在ADV83，自己创建一个ADV124，要遵守规则」「要解决这个问题，以后不要再犯，形成先检查的规则」——新增SPEC-TASK-MANAGEMENT-11单元归口路由检查，重复Epic ADV-124关闭留痕。1.2.0 · 2026-11-21 · APPROVED · Bean明确指令全员Jira-first（ADV-12-TM10）：每一个agent干活都和主控一样先建Jira大型工作与具体任务再开工，不偷偷干。1.1.0 · 2026-11-21 · Bean明确指令新增受托人规则（ADV-12-APPROVAL-20261121-TM09）：创建ADV工单必须显式设置受托人，未指派时默认创建者。1.0.0 · 2026-11-20 首批细则由Bean明确批准。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





