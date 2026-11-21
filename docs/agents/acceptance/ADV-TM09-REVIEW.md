# ADV-12-TM09 独立验收报告

- 任务:ADV-12-TM09 — SPEC-TASK-MANAGEMENT-09(ADV 工单受托人默认规则)落盘复核
- 验收人:acceptance 执行单元(独立实例,未参与本项实现与正文撰写)
- 复核时间:2026-11-21(仓库 HEAD `f7d86262d354ded1fdad9e65cf15560be280e1b3`)
- 依据:agents/tasks/ADV-12-TM09.json(schema v2,execution_mode=QUICK)、agents/runbooks/acceptance.md、.agents/skills/independent-acceptance/SKILL.md、references/task-contract.md
- 结论:4/4 AC 全部 PASS;无阻断、无未覆盖项;详见文末"发现与备注"

## 0. Preflight 与验证矩阵

- 输入版本一致性:任务包 context 全部实际存在;被验三文件(task-management.md / catalog.json / AGENTS.md)不在 git 未提交清单中,与 HEAD 提交内容一致。
- 独立性确认:本验收实例未参与 TM09 规范正文、catalog、批准记录或 route-audit 证据的撰写;仅产出本报告(任务包 scope.write 唯一文件)。
- 验证矩阵:AC-1 内容+catalog 一致性(实际读取+程序化比对) / AC-2 校验器实际运行 / AC-3 批准记录+哈希独立重算 / AC-4 证据文件读取+审计逻辑独立复现。无 UI/浏览器范围,对应步骤按手册判 NOT_APPLICABLE,不作 UI 通过声明。

## 1. AC-TM09-1:规范正文与 catalog 落盘 — PASS

expected:正文与 catalog 均含 SPEC-TASK-MANAGEMENT-09,任务管理规范 9 条规则、版本 1.1.0 一致。

actual(实际文件证据):

- docs/standards/orchestration/task-management.md:41 行为 SPEC-TASK-MANAGEMENT-09 规则行("创建或更新ADV工单时必须显式设置受托人;用户未明确指定执行人时默认指派给当前创建者(Bean账号),不得留空或依赖系统自动规则。"),第 5 行 `version: 1.1.0`;第 33-41 行规则表恰好 9 行(-01 至 -09)。
- docs/standards/catalog.json:300-376 行 SPEC-TASK-MANAGEMENT 条目,`version: "1.1.0"`(307 行),status APPROVED,rules 数组 9 条,361-365 行为 -09 条目。
- 程序化一致性比对(本次验收独立执行,py -3 json+正则):正文 9 条规则行与 catalog 9 条规则的 id/level/requirement/verification 逐条相等,`ALL_CONSISTENT: True`。

decision:PASS。

## 2. AC-TM09-2:verify_agents.py 实际运行 — PASS

expected:退出码 0 且无 FAIL 项,覆盖计数 70 项规范/577 条规则基线。

actual(实际运行证据):

- 命令:`py -3 .agents/tools/verify_agents.py`(仓库根,2026-11-21 实际执行)。
- 退出码:0;输出:`{"status": "PASS", "checks": 1593, "failed": 0, ...}`,failures 为空。
- 报告 .artifacts/agent-system/design-validation.json:status=PASS,checks=1593,failed=0,results 1593 条全部 PASS(含 92 项规范内容检查)。
- 基线独立确认:docs/standards/catalog.json specifications 实际 70 项、rules 合计 577 条(本次独立重算);校验报告含恰好 577 条 "...traceable requirement" 检查且全部 PASS,与 577 条规则一一对应。
- 报告 limitations 如实披露静态检查边界("Static checks do not establish Agent domain execution capability" 等),未虚标运行能力。

decision:PASS。

## 3. AC-TM09-3:批准记录与资产摘要 — PASS

expected:批准记录含 Bean 关于 Jira 受托人默认规则的原话与 TM09 扩展 scope;counts.rules=577;抽查资产摘要与实际文件哈希一致(UTF-8 文本 CRLF 归一化为 LF 后 SHA256)。

actual(实际证据):

- docs/agents/approvals/ADV-12-approved.json:21 行 source_quotes 含 Bean 原话"我发现一个核心问题如果同一件事，去jira创建任务的时候，没有设置受托人，如果没有特别要求指派给谁，默认就指派给自己，这个也要加入到规则里边"(与任务书逐字符一致);24 行 scope 含"2026-11-21 任务管理受托人扩展:SPEC-TASK-MANAGEMENT 升版1.1.0 新增 SPEC-TASK-MANAGEMENT-09(ADV工单必须显式设置受托人,未指派时默认创建者),批准记录 ADV-12-APPROVAL-20261121-TM09";53/55 行 counts.specifications=70、counts.rules=577。
- 资产摘要抽查(记录行 221/591/771;digest_basis:"SHA256 of UTF-8 text; CRLF normalized to LF"):
  - AGENTS.md:记录 27332b7c...861d031 = 实际重算 27332b7c...861d031,MATCH
  - docs/standards/catalog.json:记录 dda07957...7753c = 实际重算 dda07957...7753c,MATCH
  - docs/standards/orchestration/task-management.md:记录 bfe84d94...2c9bef = 实际重算 bfe84d94...2c9bef,MATCH
  - 本次为独立重算(py -3 hashlib,CRLF→LF 归一化后 SHA256),三个哈希逐字符相等。

decision:PASS。

## 4. AC-TM09-4:route-audit 与 verify-final 证据 — PASS

expected:route-audit 显示 7 个交付文件 MAPPED 无路由违规;verify-final.json 为 PASS(证据可复跑)。

actual(实际证据):

- .artifacts/agent-system/adv-tm09/route-audit-latest.json:3-4 行 `files: 7`、`violations: 0`;7 个结果条目(与 deliverables.json 数组逐项一致)status 均为 MAPPED,owners/executed_by 均为 main_orchestrator。
- 独立复现(不改写共享产物):按 agents/registry.json 各角色 write 域重新计算 7 个文件的归属,与审计记录逐文件一致;REPRODUCED_OK=True。route_audit.py 的输出路径硬编码为 .artifacts/agent-system/route-audit/,为避免覆盖他人产物,验收采用只读复现而非直接重跑工具(见备注 N-3)。
- .artifacts/agent-system/adv-tm09/verify-final.json:6 行 status=PASS,7 行 checks=1586,9 行 failed=0;2092 行 SPEC-TASK-MANAGEMENT-09 traceable requirement 检查 PASS;1586 条 results 全部 PASS。

decision:PASS。

## 5. 发现与备注

- N-1(记账差异,不影响 AC):主控派发消息称 route-audit-latest.json 为"9 文件 0 违规";实际文件为 7 文件 0 违规,与任务包 AC-TM09-4"7 个交付文件"一致。以实际文件与任务包为准,判定无路由违规;派发口径差异提请主控知悉。
- N-2(测试包预期措辞):任务包 AC-TM09-2 expected 写"覆盖计数70项规范/577条规则基线",校验器 JSON 摘要本身不直接输出 70/577 字样;基线由本次验收独立从 catalog.json 重算确认(70 项/577 条,与报告 577 条 traceable 检查对应),判定满足。
- N-3(工具输出路径):route_audit.py 将 latest.json 硬编码写入 .artifacts/agent-system/route-audit/(共享产物目录),不在本任务写域内;故未直接重跑写盘,改为按 registry 写域独立复算,结论一致。建议 route_audit.py 支持自定义输出路径以便复跑(规范改进提案范畴,不属本报告修改范围)。
- 范围披露:本轮为规范落盘静态验收,未运行 Jira 实单创建/更新验证(-09 的运行时行为属后续真实工单任务验收);无 UI/设计/浏览器范围,不涉及 UI/兼容结论。

## 6. 逐 AC 结论汇总

| AC | 判定 | 关键证据 |
| --- | --- | --- |
| AC-TM09-1 | PASS | task-management.md:5,41;catalog.json:300-376;程序化比对 ALL_CONSISTENT=True |
| AC-TM09-2 | PASS | verify_agents.py 退出码0,PASS/1593 checks/0 failed;catalog 独立重算 70 规范/577 规则 |
| AC-TM09-3 | PASS | ADV-12-approved.json:21(原话),24(TM09 scope),53/55(70/577);三资产 SHA256 独立重算一致 |
| AC-TM09-4 | PASS | route-audit-latest.json:3-4(7 文件/0 违规);verify-final.json:6-9(PASS/1586/0);审计独立复现 REPRODUCED_OK=True |

总体:PASS — SPEC-TASK-MANAGEMENT-09 规范落盘、校验基线、批准记账与路由审计证据完整一致,主控可按本报告引用的实际文件复核。

