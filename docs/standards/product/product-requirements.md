---
id: SPEC-PRODUCT-REQUIREMENTS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: product_manager
---

# 产品需求规范

规划对象：Requirements；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

从业务目标到可交付需求说明，覆盖企业知识管理中的租户、文档和检索场景。触发：新功能、范围变更或现有需求无法判定。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：业务目标、现有流程、用户证据、约束与正式决策。

输出：带REQ编号的需求说明、范围表、风险及AC映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

关键权限、数据归属或成功定义未知时暂停相关实现，完成可独立分析部分；禁止用示例填补业务决策。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

REQ-HEALTH-01：运维在本地启动v2后访问/actuator/health；HTTP200且JSON.status=UP才判健康。401、404、503和DOWN均不满足。该需求不涵盖尚未接入的数据库可用性。

### 异常或反例

“优化知识库体验、接口成功即可”没有用户、输入与成功定义，不能直接转开发任务。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：每个REQ至少关联一个可测AC，全部关键待决项有负责人，范围、权限、字段、异常、非功能和依赖均能查到具体条目。

证据目录：.artifacts/agent-system/<task>/product-requirements/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/requirement-analysis.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/product/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





