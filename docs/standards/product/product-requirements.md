---
id: SPEC-PRODUCT-REQUIREMENTS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: product_manager
---

# 产品需求规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

从业务目标到可交付需求说明，覆盖企业知识管理中的租户、文档和检索场景。触发：新功能、范围变更或现有需求无法判定。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：业务目标、现有流程、用户证据、约束与正式决策。

输出：带REQ编号的需求说明、范围表、风险及AC映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-PRODUCT-REQUIREMENTS-01 | MUST | 每项REQ写明业务问题、目标用户、触发条件和可观察结果，区分事实/假设/待确认 | 抽查每项REQ可追溯用户原话或业务证据 |
| SPEC-PRODUCT-REQUIREMENTS-02 | MUST | 定义纳入和不纳入范围、上下游影响，未明确的业务规则列为待决项 | 范围表与受影响接口/页面对应 |
| SPEC-PRODUCT-REQUIREMENTS-03 | MUST | 为管理员、成员、访客分别说明租户、资源和操作权限，不以登录等同授权 | 角色×动作×资源矩阵包含拒绝例 |
| SPEC-PRODUCT-REQUIREMENTS-04 | MUST | 每个功能覆盖正常、空数据、加载、超时、失败、重复操作及取消状态 | 逐状态映射AC或合理不适用原因 |
| SPEC-PRODUCT-REQUIREMENTS-05 | MUST | 数据字段记录含义、来源、必填、长度、格式、默认、保留周期及敏感级别 | 字段字典与接口和设计字段核对 |
| SPEC-PRODUCT-REQUIREMENTS-06 | MUST | 非功能要求写明样本量、负载、测量窗口和指标；未知预算不得编造SLA | 性能/可用性需求具备测量条件 |
| SPEC-PRODUCT-REQUIREMENTS-07 | MUST | 优先级结合价值、风险、依赖和最小交付范围，不以页面数量排期 | 每项优先级有理由和阻塞关系 |
| SPEC-PRODUCT-REQUIREMENTS-08 | MUST | 需求变更保留版本、差异、影响AC、责任人和批准来源 | 变更前后可复盘且不静默改范围 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 整理事实与待决项，画出输入输出和角色资源边界
3. 建立REQ→流程→数据→设计/API→AC映射，拆出可独立验收范围
4. 逐条检查异常、权限与非功能要求，交Bean确认业务取舍
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

关键权限、数据归属或成功定义未知时暂停相关实现，完成可独立分析部分；禁止用示例填补业务决策。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

REQ-HEALTH-01：运维在本地启动v2后访问/actuator/health；HTTP200且JSON.status=UP才判健康。401、404、503和DOWN均不满足。该需求不涵盖数据库可用性（当前健康检查不含数据库探活）。

### 异常或反例

“优化知识库体验、接口成功即可”没有用户、输入与成功定义，不能直接转开发任务。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：每个REQ至少关联一个可测AC，全部关键待决项有负责人，范围、权限、字段、异常、非功能和依赖均能查到具体条目。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/product/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





