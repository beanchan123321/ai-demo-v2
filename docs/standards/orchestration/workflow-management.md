---
id: SPEC-WORKFLOW-MANAGEMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: main_orchestrator
---

# 工作流规范

规划对象：Main Orchestrator；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

12种Workflow的选择、步骤、工具、依赖、输出和失败闭环。触发：重复性研发任务或流程更新。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务类型、Workflow索引、工具和标准注册表。

输出：Workflow Markdown/JSON、一致性检查和真实使用证据。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-WORKFLOW-MANAGEMENT-01 | MUST | 使用docs/workflows的12种类型；先选最贴近目标的一种，跨类型以依赖组合。 | workflow ID存在且任务步骤与触发一致。 |
| SPEC-WORKFLOW-MANAGEMENT-02 | MUST | 每种定义触发/输入/步骤/单元/工具/依赖/输出/AC/失败处理，JSON与可读说明对应。 | verify检查必填和引用；人工对步骤语义复核。 |
| SPEC-WORKFLOW-MANAGEMENT-03 | MUST | 工具只引用已注册ID和实际schema；不存在脚本要作为建设任务，不能虚构运行。 | probe、--help或配置与命令证据对应。 |
| SPEC-WORKFLOW-MANAGEMENT-04 | MUST | 分支条件必须明确，例如无UI不触发响应式、无镜像不触发镜像扫描。 | NOT_APPLICABLE逐项写依据而非整流程跳过。 |
| SPEC-WORKFLOW-MANAGEMENT-05 | MUST | 需审批的架构/栈/标准变化在可审阅产物形成后进入批准点。 | 审批前无相应外部/生产变更证据。 |
| SPEC-WORKFLOW-MANAGEMENT-06 | MUST | 失败保留原始日志，定位代码/用例/工具/环境；修复再跑受影响步骤。 | 前后退出码和输入摘要均保留。 |
| SPEC-WORKFLOW-MANAGEMENT-07 | MUST | 流程结果不能由静态文件完整性替代运行验证；每类按场景选有意义检查。 | 至少真实任务有成功/失败路径的执行报告。 |
| SPEC-WORKFLOW-MANAGEMENT-08 | MUST | 变更流程版本影响正在执行任务时先固定旧版本或显式迁移。 | 任务声明workflow版本或对应文件SHA256。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 识别类型和前置，选择实际需要的执行单元。
3. 按依赖执行分支，逐步收集文件和命令证据。
4. 复核失败与未覆盖，独立验收并同步Workflow和指南。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

流程文件缺项先补全并评审；工具不可用记录差异，不用另一能力静默顶替。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

bug-fixing先保存健康误判404证据，再最小修复、正负例及实际jar验证。

### 异常或反例

feature-development无条件运行所有工具，或以--list列出用例作为E2E通过。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、jira、notion。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：12种工作流定义齐全且引用真实；已选真实任务能按流程执行、定位失败并复验。

证据目录：.artifacts/agent-system/<task>/workflow-management/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





