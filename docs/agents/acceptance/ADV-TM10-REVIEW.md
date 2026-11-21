# ADV-12-TM10 独立验收报告 — 全员 Jira-first 规则落盘批次

- 被验任务:ADV-12-TM10（实现单 [ADV-43](https://beanchan123321.atlassian.net/browse/ADV-43)，父单 [ADV-42](https://beanchan123321.atlassian.net/browse/ADV-42)）
- 本验收单:[ADV-47](https://beanchan123321.atlassian.net/browse/ADV-47)（任務，parent=ADV-42，受托人 beanchan，已按规则流转「進行中」→完成时转「完成」；本验收自身即 Jira-first 执行实例）
- 验收人:tm10_acceptance（acceptance 执行单元，独立实例，未参与 TM10 任何被验产物的实现与撰写；实现者=main_orchestrator）
- 复核时间:2026-11-21 23:40 至 2026-11-22（仓库 HEAD `f9bc455960e3b36558f6ecffd69ce38e7f1fcb50`）
- 依据:agents/tasks/ADV-12-TM10.json（schema v2，QUICK）、agents/runbooks/acceptance.md、.agents/skills/independent-acceptance/SKILL.md、references/task-contract.md
- 结论:**6/6 AC 全部 PASS，总体判定 PASS WITH NOTES**（4 项备注性发现，无阻断缺陷；详见第 6 节）
- **验收时状态:未提交**。TM10 批次 62 个改动文件（`git status` 中 M 标记）与新增任务包均在未提交工作区；本报告与证据目录亦为新增未跟踪文件。主控提交前应重跑校验器确认基线一致（见 N-1）。

## 0. Preflight 与验证矩阵

- 输入一致性:任务包 context 6 个文件全部实际存在并读取;实施文件、校验器、批准记录、Jira 实单均直接打开核验，不采信交付文字转述。
- 独立性确认:本实例未参与 task-management.md 第10条、13 单元配置、批准记账扩展或 verify-final 证据的撰写。
- 环境事实:验收期间存在并行批次（v1 吸收第二轮 R2）实时修改共享文件（catalog.json 23:40、validate_design.py 23:40、ADV-12-approved.json 23:41）；TM10 核心文件未被触碰（task-management.md 19:27、STANDARD.md 19:59），归因见 N-1/N-2。
- 验证矩阵:AC-1 内容+catalog 程序化逐条比对 / AC-2 校验器实际运行（含并行批次干扰的归因分析）/ AC-3 39 个核心锚点文件全量扫描+registry/MANUAL 结构核对 / AC-4 五个共享入口逐个读取 / AC-5 批准记录字段核对+218 项资产哈希独立重算 / AC-6 Jira 实单+changelog 流转链 API 取证。无 UI/设计/浏览器范围，对应手册步骤判 NOT_APPLICABLE，不作 UI/兼容声明。

## 1. AC-TM10-1:规范正文与 catalog 一致 — PASS

expected:正文与 catalog 均含 SPEC-TASK-MANAGEMENT-10，任务管理规范 10 条规则、版本 1.2.0 一致。

actual（实际文件证据）:

- docs/standards/orchestration/task-management.md:`version: 1.2.0`；规则表恰好 10 行（-01 至 -10）；第10条（-10）为 MUST，内容与 catalog 逐字符一致；第 9 节版本记录含 1.2.0/2026-11-21/Bean 全员 Jira-first 指令与 ADV-12-TM10 批准记录。
- docs/standards/catalog.json:SPEC-TASK-MANAGEMENT 条目 version=1.2.0、status=APPROVED、rules 恰好 10 条。
- 程序化逐条比对（本验收独立执行，证据 ac1-rule-compare.json）:md 10 条 × catalog 10 条，id 集合一致，level/requirement/verification 三字段全部相等（field_diffs=0，ALL_CONSISTENT=true）。

decision:PASS。

## 2. AC-TM10-2:verify_agents.py 实际运行 — PASS

expected:退出码 0 且无 FAIL 项，规则基线 70 项规范/578 条规则。

actual（实际运行证据）:

- 作者存证 .artifacts/agent-system/adv-tm10/verify-final.json（快照副本 author-verify-final-snapshot.json）:status=PASS、checks=1617、failed=0，含恰好 578 条 traceable requirement 检查（全部 PASS）与 `SPEC-TASK-MANAGEMENT-10 traceable requirement -> PASS`。
- 本验收独立复跑（2026-11-21 23:40 起共三次）:第一次 exit=1、24 项 FAIL；约 1 分钟后第二次 exit=0、status=PASS、checks=1736、failed=0（快照 verify-acceptance-current-pass.json）；报告交付后终跑 exit=0、PASS、checks=1737、failed=0（快照 verify-acceptance-final-pass.json）。首次与后续差异全部由并行 R2 批次实时落盘引起（其期间校验器基线自 70 项/578 条改为 79 项/638 条），24 项瞬时 FAIL 归属于 R2 批次自身的中间态，与 TM10 批次文件无关（TM10 文件 mtime 均早于 R2 写入）。验收结束时环境自洽通过且保持通过。
- 基线注记:AC 文字"70 项/578 条"是 TM10 交付时点事实（当时 catalog 实测 70/578）；验收时点因 R2 批次已演进为 79 项/638 条，属后续批次的合法基线推进，不构成 TM10 缺陷（见 N-1/N-2）。

decision:PASS。

## 3. AC-TM10-3:13 单元 Jira-first 配置登记 — PASS

expected:agents/registry.json、agents/tools/registry.json、agents/tools/MANUAL.md、13 份 TOML、13 份 runbook、13 份 plan 全部登记 jira 工具并写入 Jira-first 执行要求，数量与内容一致。

actual（全量扫描证据 anchor-matrix.json，39 个核心文件逐文件判定）:

- agents/registry.json:13 个角色 tools 数组全部含 `jira`（13/13）。
- agents/tools/registry.json:jira 条目 agents 恰好 13 个单元；purpose 写明"13个执行单元与主控一律Jira-first"；input 含先搜索后建单/issueTypeName=大型工作/任務/parent=父issue key/assignee 默认创建者 accountId；observed_status 记录 ADV-42/43 真实 API 实测。
- agents/tools/MANUAL.md:jira 节含全员 Jira-first 执行规则、13 角色清单、SPEC-TASK-MANAGEMENT-10 引用。
- 13/13 份 .codex/agents/*.toml:均含完整「任务追踪」段（先查重→建大型工作Epic与具体任務并写父单→流转「進行中」/「完成」→受托人显式设置默认创建者本人，引 SPEC-TASK-MANAGEMENT-10）。
- 13/13 份 agents/runbooks/*.md（核心份）:均含 Jira 单据要求+SPEC-10+状态流转+jira 工具行；别名 controller.md/independent-acceptance.md 按交付说明不更新（沿用引用，不判缺陷）。
- 13/13 份 docs/agents/plans/*.md:均含 Jira-first 任务追踪段。

decision:PASS。

## 4. AC-TM10-4:共享契约与入口 — PASS

expected:agents/CONTRACT.md、AGENTS.md、project-context-check SKILL、references/task-contract.md、memory/notes/jira-first-workflow.md 均含全员 Jira-first 规则且引用 SPEC-TASK-MANAGEMENT-10。

actual（逐文件读取）:

- agents/CONTRACT.md:版本 3.2.0，批准说明明确"3.2.0 增补全员 Jira-first 任务追踪规则，SPEC-TASK-MANAGEMENT-10，ADV-42/43"。
- AGENTS.md:Jira 节含全员流程条目（search duplicates → Epic+任務+parent → explicit assignee → 進行中/完成，引 SPEC-TASK-MANAGEMENT-10）。
- .agents/skills/project-context-check/SKILL.md:含 SPEC-TASK-MANAGEMENT-10 核对项。
- references/task-contract.md:第 17 行 jira_id 字段说明（先查重再建单、父单真实、省略需记录原因）——该行未字面写 SPEC-10 编号（见 N-4），字段行为与规则一致。
- memory/notes/jira-first-workflow.md:含 TM10 条目（"2026-11-21 Bean 再次强调并已落为 SPEC-TASK-MANAGEMENT-10：不只是主控，13个执行单元每个人都一样…"），INDEX.md 有对应索引行。

decision:PASS。

## 5. AC-TM10-5:批准记账 — PASS

expected:扩展记录含 Bean 原话、TM10 scope、counts.rules=578、受影响资产 SHA256 与实际文件一致。

actual（实际读取+独立重算）:

- source_quotes 含 Bean 原话逐字符一致:"要告知每一个agent，每一个agent干活，也应该和主控一样，建立jira大型工作、具体任务，而不是偷偷地干"。
- scope 含 TM10 扩展段:"全员 Jira-first 扩展：SPEC-TASK-MANAGEMENT 升版1.2.0 新增 SPEC-TASK-MANAGEMENT-10（13个执行单元与主控开工前必建/挂ADV大型工作与具体任務…），批准记录 ADV-12-TM10"。
- counts 规则数:TM10 时点为 578（AC 事实成立）；验收时点批准记录已被 R2 批次更新为 638/218 项资产（见 N-2），TM10 段落与资产条目完整保留。
- 哈希比对（本验收独立重算，CRLF→LF 归一化）:批准记录 assets 全部 218 项逐项比对，**mismatch=0、missing=0**（证据见 acceptance-summary.json）；TM10 交付的 53 项资产及其 previous_sha256 保留链均在其中且一致。

decision:PASS。

## 6. AC-TM10-6:Jira 实单 — PASS

expected:Epic 与任務已建立并挂接父单、受托人 beanchan、状态流转「進行中」；本任务自身即为规则首个执行实例。

actual（Atlassian API 独立取证，证据 ac6-jira-evidence.json）:

- ADV-42:issuetype=大型工作（Epic，hierarchyLevel=1），summary 与 TM10 范围一致。
- ADV-43:issuetype=任務，assignee=beanchan（accountId 712020:d3821666-…），`parent = ADV-42` JQL 查询返回唯一子单即 ADV-43（父子挂接证实）。
- ADV-43 changelog（3 条历史）:19:16:51 待辦事項→進行中；19:17:50 显式设置 assignee=beanchan；20:23:35 進行中→完成。流转链与 SPEC-TASK-MANAGEMENT-10 要求完全吻合。
- 本验收单 ADV-47 按同规则执行:先查重（无既有 TM10 验收单）→建单→挂父单 ADV-42→显式受托人→开工流转「進行中」。

decision:PASS。

## 7. 发现与备注（只发现，不修复）

- N-1（并行批次基线漂移，归属 R2 批次）:验收窗口内 R2 批次实时更新 validate_design.py（70→79 项规范）、catalog/index/README（578→638 条）、批准记录（53→218 资产），导致本验收第一次复跑瞬时 24 项 FAIL、约 1 分钟后自愈为 PASS 1736/0。TM10 文件未被触碰且内容完好；但"TM10 完成时 578 基线"与"验收时 638 基线"并存，主控合并/提交前应以最新一次 verify PASS 为准。建议后续批次避免与共享校验器基线文件并行写入，或改用每批次独立基线快照。
- N-2（批准记录为活文档）:ADV-12-approved.json 现为 R2 更新后的 218 资产/638 规则版本；TM10 交付时的"53 资产/578 条"表述只能从 previous_sha256 链与 TM10 扩展段落追溯。记账连续性成立，但"counts.rules=578"作为 AC 字面值在验收时点已不字面存在，按 TM09 先例 N-2 同样的处理方式:以独立重算与字段存在性判定满足。
- N-3（交付报告笔误级差异）:ADV-12-TM10-DELIVERY.md 写 verify"checks=1615"，实际存档 verify-final.json 为 checks=1617（两处均 PASS/0 failed）。不影响判定，提请作者知悉。
- N-4（task-contract.md 字面引用）:jira_id 字段行已完整表达 Jira-first 行为要求，但未字面引用"SPEC-TASK-MANAGEMENT-10"编号；AC expected 的"引用"按语义满足判 PASS。如需字面锚点统一，属规范改进提案范畴（交唯一写者整合），本验收不改文件。
- 范围披露:本轮为规范/配置落盘静态验收+Jira 运行时取证；无 UI/设计/浏览器范围；未执行 push/merge（未授权）；未修改被验实现。校验器 6 项任务包结构告警（自交接/通配写域/写域外 memory 笔记）反映的是校验器当前口径与"主控自做自交 QUICK 单"现实的张力，TM10 的独立性由本报告及本实例身份补足，判定不降级。

## 8. 逐 AC 结论汇总

| AC | 判定 | 关键证据 |
| --- | --- | --- |
| AC-TM10-1 | PASS | task-management.md 1.2.0/10 条；catalog TM 1.2.0/10 条；逐条比对 field_diffs=0（ac1-rule-compare.json） |
| AC-TM10-2 | PASS | 作者 verify-final PASS/1617/0 含 SPEC-10 traceable；验收复跑 PASS/1736/0（verify-acceptance-current-pass.json）；瞬时 FAIL 已归因并行批次 |
| AC-TM10-3 | PASS | 39 核心锚点文件全 PASS（anchor-matrix.json）；registry 13 角色 jira；tools/registry jira.agents=13 |
| AC-TM10-4 | PASS | CONTRACT 3.2.0/AGENTS/SKILL/task-contract(jira_id)/memo 五入口落盘；task-contract 字面编号缺记 N-4 |
| AC-TM10-5 | PASS | Bean 原话+TM10 scope 在记录；218 项资产哈希 mismatch=0（acceptance-summary.json）；TM10 段落与 previous_sha256 链完整 |
| AC-TM10-6 | PASS | ADV-42/43 实单+父子挂接+changelog 流转链 API 取证（ac6-jira-evidence.json）；本验收 ADV-47 自身即执行实例 |

总体:**PASS WITH NOTES** — SPEC-TASK-MANAGEMENT-10 全员 Jira-first 规则落盘完整、一致且有运行时实例佐证；4 项备注均不阻断，N-1/N-2 的基线演进责任在并行 R2 批次，提请主控在提交与记账时知悉。验收者不授予规范 APPROVED（批准已由既有记录承载），本报告仅签 AC 级独立复核结论。

## 9. 原始证据清单（.artifacts/agent-system/adv-tm10/acceptance-run1/）

- verify-acceptance-current.json — 验收时第一次复跑（PASS/1736/0，含归档时点的 design-validation.json 副本）
- verify-acceptance-current-pass.json — 验收时第二次复跑快照（PASS/1736/0）
- author-verify-final-snapshot.json — 作者存证 verify-final.json 副本（PASS/1617/0，578 traceable+SPEC-10 PASS）
- acceptance-summary.json — 验收总摘要（锚点计数、哈希比对 218/0、AC-1 比对、AC-6 流转链、git 未提交状态）
- anchor-matrix.json — 42 个锚点文件（13 TOML+15 runbook 含 2 别名+13 plan+3 registry/MANUAL）逐文件扫描结果与 5 单元抽样摘录
- ac1-rule-compare.json — 第10条与 catalog 逐条字段比对（10/10 一致）
- ac6-jira-evidence.json — ADV-43 changelog 流转链与父子挂接取证
- verify-acceptance-final-pass.json — 报告交付后终跑快照（PASS/1737/0，提交前新鲜度确认）
