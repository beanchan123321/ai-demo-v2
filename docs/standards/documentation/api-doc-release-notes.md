---
id: SPEC-API-DOC-RELEASE-NOTES
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: tech_writer
---

# 接口文档与发布说明规范

规划对象：Documentation；来源：ADV-44-SC-001 §4.4（v1 docs/17-delivery-and-enablement TECHNICAL_WRITING_AND_API_DOCS.md TW v1.0，环境绑定已剥离）。

## 1. 目的和适用范围

受控 Markdown 接口契约文档、双视角 Release Notes、排障 Runbook 与知识库除陈三项文档产物纪律。触发：接口契约新增或变更、重要版本发布、P0/P1 故障解决或隐蔽陷阱沉淀、季度文档除陈。责任单元：tech_writer；协作：solution_architect（契约评审）、java_developer（接口要素供给）、main_orchestrator（发布物对照）。

输入：接口契约评审记录、发布物清单、故障复盘记录。输出：契约文档、Release Notes、Runbook 沉淀、季度除陈巡检记录。

## 2. 适用技术栈与事实源

接口文档依赖（springdoc/knife4j）保留但默认关闭，网关不保留 /v3/api-docs、/doc.html 路由（AGENTS.md 口径）；契约文档以受控 Markdown 为事实源。文档结构按 SPEC-DOCUMENTATION-STRUCTURE 执行。

## 3. 设计原则

契约文档是受控产物不是运行时副作用；发布说明分业务与运维双视角；故障知识三日沉淀，文档季度除陈；环境绑定细节不入正文。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-API-DOC-RELEASE-NOTES-01 | MUST | 接口契约文档为受控 Markdown（对应接口文档依赖保留但默认关闭的项目口径），严禁为出文档临时打开线上 Swagger；每条接口包含七要素：①路径/HTTP 方法/鉴权级别；②传输加密与信封要求标注位（剥离 v1 SM4 管线绑定，保留可折叠要素；管线落地后按 SPEC-DATA-SECURITY-03 引用）；③请求参数表（字段名/类型/必填/长度上限对齐数据字典、枚举说明）；④响应体示例（统一信封与分页结构，大数值 ID 以字符串返回口径标注）；⑤错误码与业务异常说明；⑥幂等与限流/上限约束；⑦变更日期与兼容性说明（对齐 SPEC-API-DESIGN-08 兼容评估） | 契约文档七要素齐备性抽查；无临时开 Swagger 操作记录 |
| SPEC-API-DOC-RELEASE-NOTES-02 | MUST | 重要版本发布时产出双视角 Release Notes：业务/用户视角（新增功能、交互优化、问题修复、已知限制，统一业务术语，禁贴内部表名与类名）；运维/升级视角（同发耦合服务、新增必填环境变量、必跑迁移 SQL 路径、需重发布的配置项、行为变更与回滚顺序） | Release Notes 双视角结构核对；运维视角逐项与实际发布物对照 |
| SPEC-API-DOC-RELEASE-NOTES-03 | MUST | 排障 Runbook 与知识库除陈：每次解决 P0/P1 故障或踩到隐蔽技术陷阱，在 3 个工作日内按「现象→排查口诀→根因→修复命令→预防措施」五段式沉淀至约定知识库载体；每季度文档除陈巡检：下线模块文档移入 archive，失效规范标注退役并指向接替文档（与 SPEC-DOCUMENTATION-STRUCTURE-07 一致，不重复立条） | 沉淀记录日期与五段结构核对；季度巡检记录与死链扫描 |

## 5. 实施步骤与推荐做法

1. 接口契约评审后按七要素落受控 Markdown，变更同步兼容性说明。
2. 重要版本发布前产出双视角 Release Notes，运维视角逐项与发版台账对照。
3. P0/P1 故障解决后 3 个工作日内完成五段式 Runbook 沉淀；季度执行除陈巡检并记录。

## 6. 禁止事项、失败及例外

禁止为出文档临时打开线上 Swagger；禁止契约文档缺要素发布；禁止 Release Notes 贴内部表名与类名；禁止故障沉淀逾期；禁止失效文档静默留存；禁止无批准例外。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：新接口按七要素落受控文档并在变更列记录兼容性评估；发布说明运维视角列明同发耦合服务与迁移 SQL 路径。

反例：为生成接口文档临时打开线上 Swagger 暴露内部接口明细；Release Notes 只写「优化若干体验」无升级视角；季度除陈跳过导致死链堆积。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。契约文档、Release Notes、Runbook、巡检记录入 .artifacts/agent-system/<task>/api-doc-release-notes/。可判定验收：DOC-01~03 逐条有产物或说明不适用依据；无临时开 Swagger 操作记录。

Workflow：docs/workflows/documentation-sync.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 / 2026-11-21 / 初版生效（v1 吸收第二轮，Bean 批准）。批准号 ADV-12-APPROVAL-20261121-R2；来源任务 ADV-44（提案 ADV-44-SC-001）；批准记录见 docs/agents/approvals/ADV-12-approved.json（round2_approval）。

关联：SPEC-API-DESIGN-08（兼容评估）、SPEC-DATA-SECURITY-03（传输加密标注位，管线落地后引用）、SPEC-DOCUMENTATION-STRUCTURE-07（除陈一致）、SPEC-RELEASE-CONFIG-MANAGEMENT-05（发版台账对照）。跨域冲突以更严者为准；实质修改按 docs/standards/LIFECYCLE.md 先立新 DRAFT。

