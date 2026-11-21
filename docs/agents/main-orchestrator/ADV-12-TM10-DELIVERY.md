# ADV-12-TM10 交付报告 — 全员 Jira-first 规则落盘

- 任务：ADV-12-TM10（Jira：[ADV-43](https://beanchan123321.atlassian.net/browse/ADV-43)，父单 [ADV-42](https://beanchan123321.atlassian.net/browse/ADV-42)）
- 执行者：main_orchestrator（主控）
- 日期：2026-11-21
- 批准来源：Bean 会话原话「要告知每一个agent，每一个agent干活，也应该和主控一样，建立jira大型工作、具体任务，而不是偷偷地干」（已转录进 docs/agents/approvals/ADV-12-approved.json source_quotes）
- 执行模式：QUICK（规范落盘+配置一致性，无业务代码变更）

## 1. 变更摘要

核心规则 SPEC-TASK-MANAGEMENT-10（MUST）：13个执行单元与主控一致执行 Jira-first——接包后开工前先查重并建立/挂接 ADV 大型工作（Epic）与具体任務（写明父单）；实际开工流转「进行中」，完成流转「完成」；ADV 工单 key 写入任务包或交付记录；Jira 不可用时保留 LOCAL 号与同步待办，不编造工单号。

变更分布：
- 规范：docs/standards/orchestration/task-management.md 1.1.0→1.2.0（新增第10条+第1/4/6/7/9节配套）；STANDARD.md 1.0.0→1.1.0（汇总表+细则行9→10条）；catalog.json（TM 条目 10 条规则/1.2.0/新哈希绑定）；index.json（STD-ORCHESTRATION 1.1.0+history）；README.md（578 条基线）。
- 校验基线：.agents/tools/validate_design.py 规则总数 577→578；agents/tasks/ADV-12-DESIGN.json 引用版本同步。
- 工具登记：agents/registry.json 13 单元全部登记 jira；agents/tools/registry.json jira.agents 扩至 13 单元、purpose/input/observed_status 更新（ADV-42/43 实测）；agents/tools/MANUAL.md jira 节同步（适用角色/输入/历史观察）。
- 执行契约：13 份 .codex/agents/*.toml、13 份 agents/runbooks/*.md（别名 controller/independent-acceptance 不改）、13 份 docs/agents/plans/*.md 全部写入 Jira-first 任务追踪要求与 jira 工具行。
- 共享入口：agents/CONTRACT.md 3.1.0→3.2.0（§3 调度规则、§10 审计句）；AGENTS.md Jira 节新增全员 Jira-first 条目；.agents/skills/project-context-check/SKILL.md 接包核对项；references/task-contract.md 新增 jira_id 字段说明。
- 协作文档：docs/agents/COLLABORATION.md 新增「任务追踪（Jira-first）」节；docs/agents/jira-sync/RULES.md 新增「执行单元 Jira-first」节。
- 记忆：memory/notes/jira-first-workflow.md 追加 TM10 条目（INDEX 行结论同步更新）。
- 批准记账：docs/agents/approvals/ADV-12-approved.json：source_quotes 追加 Bean 原话；scope 追加 TM10 扩展；counts.rules 577→578；updated_at 刷新；53 个受影响资产 SHA256 重算（previous_sha256 保留），与全部磁盘文件一致（ mismatches=0 ）。

## 2. 验证证据

- py -3 .agents/tools/verify_agents.py：退出码 0，status PASS，checks=1615，failed=0（报告归档 verify-final.json）。
- py -3 .agents/tools/route_audit.py --files .artifacts/agent-system/adv-tm10/deliverables.json（57 个交付文件，主控执行，主控写域文件按 --self-done 记例外）：退出码 0，violations=0。
- memory 笔记不在 registry 写域登记内（与 TM09 先例一致），未列入交付清单，按记忆写入纪律单独披露。

## 3. AC 状态

| AC | 判定 | 证据 |
| --- | --- | --- |
| AC-TM10-1 规范/catalog 一致 | PASS | task-management.md:41-42 第10条；catalog.json SPEC-TASK-MANAGEMENT rules=10 version=1.2.0 |
| AC-TM10-2 验证器通过 | PASS | verify-final.json status=PASS checks=1615 failed=0 |
| AC-TM10-3 13单元配置 | PASS | registry/tools/MANUAL + 13 TOML + 13 runbook + 13 plan（脚本逐文件锚点校验 72 处 OK 0 SKIP） |
| AC-TM10-4 共享契约 | PASS | CONTRACT 3.2.0、AGENTS.md、SKILL、task-contract 逐处落盘 |
| AC-TM10-5 批准记账 | PASS | ADV-12-approved.json 原话/scope/counts/53 资产哈希 mismatch=0 |
| AC-TM10-6 Jira 实单 | PASS | ADV-42（Epic）+ADV-43（任務，parent=ADV-42）受托人 beanchan，状态「進行中」；本任务自身即首个执行实例 |

总体状态：NEEDS_REVIEW（待独立验收签发后转 PASS）。

## 4. 未完成与移交

- 独立验收：NOT_RUN——两次委派 acceptance/worker 实例均长时间无响应（wait 超 10 分钟，无产物、无消息），由主控中断；本报告为作者自测，任务包保持 NEEDS_REVIEW。后续可随时派独立实例按任务包 AC 复核（对照 docs/agents/acceptance/ADV-TM09-REVIEW.md 先例）。
- push/merge：未授权，保持本地。
- 其他 AI 工具的会话内记忆同步：超出本仓库范围，由各工具自身约定处理（仓库 memory/ 已更新）。
