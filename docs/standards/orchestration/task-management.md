---
id: SPEC-TASK-MANAGEMENT
status: APPROVED
content_status: COMPLETE
version: 1.5.0
owner: main_orchestrator
---

# 任务管理规范

规划对象：Main Orchestrator；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

任务标识、范围、AC、状态、变更和跟踪。触发：新任务、需求变化、阻塞或交接。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。2026-11-21起按SPEC-TASK-MANAGEMENT-10执行全员任务追踪义务，2026-11-22迁移后为Jira / Notion-first，13个执行单元与主控一致执行；2026-11-23起按SPEC-TASK-MANAGEMENT-12/13把需求单与缺陷单纳入全流程Jira / Notion监管。

输入：用户指令、Jira / Notion ADV历史、实际项目文件和规范索引。

输出：任务包、任务状态与AC结果映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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
| SPEC-TASK-MANAGEMENT-10 | MUST | 所有执行单元与主控一致执行Jira / Notion-first：接包后开工前先搜索ADV查重，建立/挂接大型工作与任务并写明父单；实际开工流转「进行中」，完成流转「完成」；ADV工单key写入任务包或交付记录。Jira / Notion不可用时保留LOCAL号与同步待办，不编造工单号。 | 任务包/交付记录含真实ADV工单key与状态流转记录；无单开工视为违规；离线例外有LOCAL号与同步待办。 |
| SPEC-TASK-MANAGEMENT-11 | MUST | 建单或挂接前必须先做单元路由检查：先定位执行单元的归口大型工作（Jira / Notion 项目内与本单元同名的「<unit_id> · 单元大型工作」，如 main_orchestrator→ADV-1、tech_writer→ADV-11），再执行查重、建任务、设显式受托人；不得为已在归口大型工作管辖的工作新建重复大型工作；归口缺失或歧义时报告主控裁决，不自行另建。 | 新任务 parent 为该单元归口大型工作 key；任务包/交付记录含路由检查证据（归口单 key、查重结果、受托人）。 |
| SPEC-TASK-MANAGEMENT-12 | MUST | 需求类变更（新增/修改需求、验收标准或范围变化）必须建/挂Jira / Notion需求单（类型需求WQ4M52L8，父单=ADV-2需求归口，受托人显式，默认创建者本人），并维护需求迭代记录docs/requirements/iterations/<task>/iteration.md；迭代记录与需求单key互相引用，记录变更原因、影响范围、AC变化与批准来源。 | 需求单key可打开且parent=ADV-2；迭代记录文件存在且含需求单key；无需求单开工视为违规。 |
| SPEC-TASK-MANAGEMENT-13 | MUST | 测试/评审/验收验出的bug必须建/挂Jira / Notion缺陷单（类型缺陷AAHyEVgz，受托人=修复归属单元账号，父单=对应单元大型工作）监管修复闭环：开工流转「修复中/进行中」，修复完成待回归说明证据，复验通过流转「完成」；禁止只用口头或文档记录bug。 | 缺陷单key可打开、受托人与修复归属一致；状态流转记录与回归证据对应；复验通过前缺陷单不流转完成。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对现状与追踪记录，形成可执行范围和AC。
3. 生成任务包/状态并校验，执行过程中更新证据与阻塞。
4. 逐AC复核结果，独立签署后更新ADV，未完成保持显式状态。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

关键输入缺失用BLOCKED；外部追踪不可用先本地落包并保留LOCAL号与同步待办，不编造工单号/状态。无ADV单据直接开工、交付后补假单据、只在本地记录不建单均违反SPEC-TASK-MANAGEMENT-10；工单key缺失或不可打开的交付按NEEDS_REVIEW处理。受托人必须显式可追踪：无明确指派时按SPEC-TASK-MANAGEMENT-09默认当前创建者，不允许无主工单。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

ADV-12-HEALTH的AC指定200/UP成功、401/404失败，并列出实际smoke文件和回归命令。

### 异常或反例

一项“完成知识平台所有能力”任务没有文件范围或AC，或者将失败任务改成完成以满足计划；创建ADV工单时不设置受托人留空，或以“之后再指派”为由交付无主单据，违反SPEC-TASK-MANAGEMENT-09。执行单元接到任务后不建/不挂ADV单据就修改交付文件，或交付记录里写了一个Jira / Notion查不到的工单号，违反SPEC-TASK-MANAGEMENT-10。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、ones。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：ID唯一、上下文有效、写域和命令合法；每条AC有状态、证据和独立复核，未决项可追踪。

证据目录：.artifacts/agent-system/<task>/task-management/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.5.0 · 2026-11-23 · APPROVED · Bean明确指令需求与缺陷全流程Jira / Notion监管（LOCAL-20261123-Jira / Notion-FIGMA）：需求类变更建/挂需求单并维护需求迭代记录（TM-12），验出bug建/挂缺陷单监管修复闭环（TM-13）。1.4.0 · 2026-11-22 · APPROVED · Bean指令项目管理与Wiki迁移至Jira / Notion（ADV-14）：任务追踪/受托人/单元归口路由检查改Jira / Notion-first（projectID ADV，单元归口大型工作ADV-1~13），Jira / Notion不可用仍保留LOCAL号与同步待办。1.3.0 · 2026-11-22 · APPROVED · Bean明确指令建单先检查（ADV-12-APPROVAL-20261122-TM11）：「为什么这些jira没有创建在ADV83，自己创建一个ADV124，要遵守规则」「要解决这个问题，以后不要再犯，形成先检查的规则」——新增SPEC-TASK-MANAGEMENT-11单元归口路由检查，重复Epic ADV-124关闭留痕。1.2.0 · 2026-11-21 · APPROVED · Bean明确指令全员Jira-first（ADV-12-TM10）：每一个agent干活都和主控一样先建Jira大型工作与具体任务再开工，不偷偷干。1.1.0 · 2026-11-21 · Bean明确指令新增受托人规则（ADV-12-APPROVAL-20261121-TM09）：创建ADV工单必须显式设置受托人，未指派时默认创建者。1.0.0 · 2026-11-20 首批细则由Bean明确批准。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





