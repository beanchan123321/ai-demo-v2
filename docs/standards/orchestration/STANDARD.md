---
id: STD-ORCHESTRATION
status: APPROVED
content_status: COMPLETE
version: 1.2.6
owner: main_orchestrator
---

# 主控调度领域总则

## 1. 目的和适用范围

任务调度、依赖、证据与交付。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| Agent 调度 | `docs/standards/orchestration/agent-dispatch.md` | 按矩阵派发与任务包交接 |
| 路由矩阵 | `docs/standards/orchestration/routing-matrix.md` | 写域归属与唯一责任单元 |
| 任务管理 | `docs/standards/orchestration/task-management.md` | ADV 查重建单与任务包schema |
| 工作流管理 | `docs/standards/orchestration/workflow-management.md` | 12类工作流选择与注册 |
| 交付验收 | `docs/standards/orchestration/delivery-acceptance.md` | 逐AC证据与状态分离 |
| 发布配置管理 | `docs/standards/orchestration/release-config-management.md` | 配置基线Git先行与漂移 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-AGENT-DISPATCH-01 | 按任务所需交付物选择单元，单元选择以 SPEC-ROUTING-MATRIX 路由矩阵为准；主会话自做仅限QUICK且交付全部落在主控写域，其余按矩阵归属单元并按 agents/runbooks/<unit>.md 手册在单会话内切换执行，不启动全队。 | 计划中每个参与单元有具体输入/输出/AC；无交付责任不得启动；主控自做对照 ROUTE-03 判据。 |
| SPEC-AGENT-DISPATCH-02 | 禁止 spawn 子 Agent / invoke_subagent（2026-11-29 ADV-153 Bean 指令：多 Agent 并发压垮 LLM 网关且 Antigravity 子 Agent 4 倍计费）；跨写域工作以任务包约束，在单会话内按角色手册顺序切换完成。 | 交付摘要无子 Agent 记录；跨写域交接有任务包与角色切换记录。 |
| SPEC-ROUTING-MATRIX-01 | 每个交付文件先归属唯一责任单元（以 agents/registry.json 写域为准，跨写域拆分交付），再按路由矩阵选择执行者。 | 路由判定表逐文件记录归属单元与依据；route-audit 结果无 UNROUTED。 |
| SPEC-ROUTING-MATRIX-04 | 交付前对每个交付文件运行 route-audit：反查写域归属单元与实际执行者，不一致记例外；UNROUTED 或未记录例外不得宣布交付。 | route-audit 退出 0 或例外记录完整；结果留 .artifacts/agent-system/<task>/route-audit/。 |
| SPEC-TASK-MANAGEMENT-01 | 先搜索ADV避免重复，再建立/更新任务；离线本地任务保留LOCAL号及同步待办。 | 任务有可打开的ADV链接或明确离线原因。 |
| SPEC-TASK-MANAGEMENT-02 | 任务包用schema_version=2，from/to不同，goal是可观察结果。 | task_packet校验通过；未知字段和无效结构应失败。 |
| SPEC-TASK-MANAGEMENT-09 | 创建/更新ADV工单必须显式设置受托人；未明确指定时默认当前创建者。 | 工单assignee非空且与用户指令或默认规则一致。 |
| SPEC-TASK-MANAGEMENT-10 | 所有执行单元与主控一致Jira / Notion-first：开工前查重并建立/挂接大型工作与任务（写父单），开工「进行中」完成「完成」，工单key入任务包/交付记录。 | 任务包/交付记录含真实ADV工单key；无单开工判违规；离线例外有LOCAL号与同步待办。 |
| SPEC-TASK-MANAGEMENT-12 | 需求类变更建/挂Jira / Notion需求单（父单=ADV-2）并维护需求迭代记录，迭代记录与需求单key互相引用。 | 需求单key可打开且parent=ADV-2；迭代记录存在且含需求单key。 |
| SPEC-TASK-MANAGEMENT-13 | 验出的bug建/挂Jira / Notion缺陷单（AAHyEVgz）监管修复闭环，复验通过才流转完成。 | 缺陷单key可打开、受托人与修复归属一致；状态流转与回归证据对应。 |
| SPEC-WORKFLOW-MANAGEMENT-01 | 使用docs/workflows的12种类型；先选最贴近目标的一种，跨类型以依赖组合。 | workflow ID存在且任务步骤与触发一致。 |
| SPEC-WORKFLOW-MANAGEMENT-02 | 每种定义触发/输入/步骤/单元/工具/依赖/输出/AC/失败处理，JSON与可读说明对应。 | verify检查必填和引用；人工对步骤语义复核。 |
| SPEC-DELIVERY-ACCEPTANCE-01 | 交付逐AC映射实现文件、验证命令、期望/实际和证据；摘要不能代替原始输出。 | 随机AC可追到可读日志和当前文件。 |
| SPEC-DELIVERY-ACCEPTANCE-02 | 分别记录modified/new与实际原因；包含未跟踪文件，不只git diff。 | 文件清单与目录/内容摘要一致。 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [Agent 调度规范](agent-dispatch.md)：8条规则，main_orchestrator，feature-development
- [路由矩阵规范](routing-matrix.md)：4条规则，main_orchestrator，feature-development
- [任务管理规范](task-management.md)：15条规则，main_orchestrator，feature-development
- [工作流规范](workflow-management.md)：8条规则，main_orchestrator，feature-development
- [交付验收规范](delivery-acceptance.md)：8条规则，main_orchestrator，feature-development

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：以任务包和真实证据作主控判断。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

system-verify/system-tests。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED；1.2.0于2026-11-23随任务管理规范1.5.0同步TM-12/TM-13全流程Jira / Notion监管细则；1.2.6于2026-12-03随任务管理规范1.8.0同步TM-15 Epic → Story → 执行Task层级绑定与细则规则计数（15条）。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


