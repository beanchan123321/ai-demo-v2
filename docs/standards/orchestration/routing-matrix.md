---
id: SPEC-ROUTING-MATRIX
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: main_orchestrator
---

# 路由矩阵规范

规划对象：Main Orchestrator；任务：ADV-12 路由治理扩展。已由Bean明确批准并即时生效；批准来源与内容摘要见 docs/agents/approvals/ADV-12-approved.json（ADV-12-APPROVAL-20261121-ROUTE）。

## 1. 目的和适用范围

把“专业的事给专业的单元做”落实为可机械核对的执行单元选择规则：任何交付文件先归属唯一责任单元，再决定自做或派发。触发：任何产生交付文件的任务。责任单元：main_orchestrator；具体执行单元见第5节矩阵。

输入：交付文件清单、agents/registry.json 写域、执行模式与任务包。输出：路由判定表、任务包、路由审计记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md、agents/registry.json（唯一写域事实源）及docs/quality/DECISIONS.md优先。不为路由引入新工具；审计复用现有 agent-system Python 运行时。

## 3. 设计原则

写域归属是路由的第一判据，任务描述是第二判据；规则必须对应可验证的文件路径与单元配置。矩阵是路由的机械依据，主控不保留“顺手都自己做”的裁量空间。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-ROUTING-MATRIX-01 | MUST | 每个交付文件先归属唯一责任单元（以 agents/registry.json 写域为准，跨写域拆分交付），再按路由矩阵选择执行者。 | 路由判定表逐文件记录归属单元与依据；route-audit 结果无 UNROUTED。 |
| SPEC-ROUTING-MATRIX-02 | MUST | 跨写域任务先落任务包（JSON），指定目标单元、具体写域、AC 与 verify 命令；无任务包不得在单会话内切换其他责任单元角色执行。 | task_packet.py 通过；角色切换前记录任务包路径。 |
| SPEC-ROUTING-MATRIX-03 | MUST | 主控自做仅限 QUICK 且交付全部落在主控写域（以 agents/registry.json 当前记载为准）；STANDARD 及以上涉及其他单元写域必须派发，例外须记录规则ID、理由并交独立复核。 | route-audit 的 SELF-DONE 例外清单逐条有理由与复核记录。 |
| SPEC-ROUTING-MATRIX-04 | MUST | 交付前对每个交付文件运行 route-audit（py -3 .agent/tools/route_audit.py）：反查写域归属单元与实际执行者，不一致记例外；UNROUTED 或未记录例外不得宣布交付。 | route-audit 退出 0 或例外记录完整；结果留 .artifacts/agent-system/<task>/route-audit/。 |

## 5. 实施步骤与路由矩阵

执行单元选择矩阵（写域以 agents/registry.json 为准；同文件跨写域时按交付主体拆分）：

| 任务特征 | 默认执行单元 | 典型交付 |
| --- | --- | --- |
| 需求分析、用户故事、验收标准 | product_manager | docs/requirements/**、docs/standards/product/** |
| 架构、API/数据库设计、技术选型 | solution_architect | docs/architecture/**、docs/standards/architecture|database|api/** |
| UI/UX/Figma、页面与组件设计 | ui_ux_designer | docs/design/**、docs/standards/ui-ux|design-system|interaction|responsive/** |
| 服务端 Java 实现 | java_developer | src/main/java/**、src/main/resources/**、src/test/java/** |
| 前端页面与组件实现 | vue_developer | frontend/**、src/**/*.vue|ts|tsx|css|scss |
| 代码评审、质量门禁口径 | code_reviewer | docs/reviews/**、docs/standards/testing/code-quality|sonar-rules|code-review|quality-gates.md |
| 测试策略/用例/自动化/回归执行 | ai_test_engineer | quality/**、src/test/java/**/*IT.java、scripts/test/**、docs/testing/** |
| 安全审查与扫描处置 | security_engineer | docs/security/**、security/**、docs/standards/security/** |
| CI/CD、部署、Docker、监控 | devops_engineer | ops/**、scripts/**、.github/workflows/**、docs/deployment/** |
| 用户文档、经验库、文档治理 | tech_writer | README.md、docs/guides/**、docs/changelog/**、docs/notes/** |
| 数据字典、数仓/BI 规范 | data_engineer | docs/architecture/data/**、docs/standards/data-warehouse/**、docs/data/** |
| 独立验收、缺陷复测 | acceptance | docs/agents/acceptance/**、docs/standards/acceptance/** |
| 主控域文档/注册表/校验脚本、统筹与例外裁决 | main_orchestrator | docs/agents/**、agents/**、docs/references/**、.agent/**、docs/standards/orchestration/** |

路由步骤：1) 列交付文件清单并逐文件归属单元；2) 按 execution_mode 决定 QUICK 自做或 STANDARD/FULL 角色切换；3) 跨写域落任务包，在单会话内按 agents/runbooks/<unit>.md 手册顺序切换执行（禁止 spawn 子 Agent，ADV-153）；4) 交付前运行 route-audit 并归档结果。

## 6. 禁止事项、失败及例外

禁止把本矩阵当“全员启动”依据——路由只选必需单元，多数任务仍只涉及1-2个单元。禁止以写域相邻、历史惯例或省事为由偏离矩阵；偏离=例外，须记录规则ID、理由、风险与独立复核。禁止为路由改写 agents/registry.json 写域；写域调整走规范变更流程。审计工具不可用时逐文件人工对照并留证据，不得虚报 route-audit 通过。

## 7. 实施示例与反例

### 正常实例

经验沉淀任务交付 docs/notes/**：归属 tech_writer，落任务包后在单会话内按 tech_writer 手册切换执行；主控仅写 agents/tasks/*.json 与统筹文档；交付前 route-audit 全部 MAPPED。

### 异常或反例

主控未切角色直接替 tech_writer 写 docs/notes/**（STANDARD 违反 ROUTE-03）；交付文件未归属单元即开工（UNROUTED）；以“顺手改一行”为由跳过任务包与角色切换（违反 ROUTE-02）。

## 8. 验证、工具和证据

适用工具：repository、agent-system。命令：route-audit（py -3 .agent/tools/route_audit.py）、system-verify。审计判定 MAPPED（唯一归属）、MULTI（跨写域需拆分）、UNROUTED（未归属=违规）；SELF-DONE 例外需理由+独立复核记录。证据目录：.artifacts/agent-system/<task>/route-audit/。

可判定验收：每个交付文件可追到唯一归属单元与实际执行者；例外可追到理由、规则ID与复核记录。

## 9. 版本、评审及维护

1.1.0 · 2026-11-29 · APPROVED · Bean指令双端禁用子 Agent（ADV-153）：ROUTE-02/路由步骤/实例改单会话角色切换口径。1.0.0 · 2026-11-21 · APPROVED · Bean明确批准路由矩阵与审计闭环（ADV-12-APPROVAL-20261121-ROUTE）；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新DRAFT统一审核。关联领域总则：docs/standards/README.md。
