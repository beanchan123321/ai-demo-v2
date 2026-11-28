---
id: SPEC-WORKFLOW-MANAGEMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: main_orchestrator
---

# 工作流规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

12种Workflow的选择、步骤、工具、依赖、输出和失败闭环。触发：重复性研发任务或流程更新。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务类型、Workflow索引、工具和标准注册表。

输出：Workflow Markdown/JSON、一致性检查和真实使用证据。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

流程文件缺项先补全并评审；工具不可用记录差异，不用另一能力静默顶替。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

bug-fixing先保存健康误判404证据，再最小修复、正负例及实际jar验证。

### 异常或反例

feature-development无条件运行所有工具，或以--list列出用例作为E2E通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：12种工作流定义齐全且引用真实；已选真实任务能按流程执行、定位失败并复验。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





