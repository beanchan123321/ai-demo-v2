# LOCAL-ROUTE-EXPWRITE 独立验收报告

- 验收任务：LOCAL-ROUTE-EXPWRITE-ACC（FULL 模式独立验收）
- 被验收任务：agents/tasks/LOCAL-ROUTE-EXPWRITE.json（tech_writer 执行，包内 status=PASS）
- 验收单元：acceptance（本单元未参与被验产物实现，未读取执行者自述作为判定依据）
- 验收日期：2026-11-21
- 适用规范：STD-ACCEPTANCE 1.0.0（APPROVED）

## 总体判定

**PASS**。两份交付文件实际存在、内容完整；AC-EXP6-1 四要素齐全且抽查事实与源文件一致；AC-EXP6-2 索引行符合预期且未破坏既有行；独立复跑 route-audit 退出码 0，2 个交付文件均 MAPPED 且执行者 tech_writer 一致。

## AC-EXP6-1：07-routing-governance.md 内容与事实一致性

### 检查项 1：核心结论（SPEC-ROUTING-MATRIX 4 条 MUST）

- 预期：含 SPEC-ROUTING-MATRIX 4 条 MUST 的核心结论。
- 实际证据：文档"核心结论"节逐条列出 01（交付文件先归属唯一责任单元，route-audit 结果无 UNROUTED）、02（委派先落任务包 JSON，无任务包不得 spawn）、03（主控自做仅限 QUICK 且交付全部落在主控写域）、04（交付前逐文件 route-audit，UNROUTED 或未记例外不得宣布交付，结果留 .artifacts/agent-system/<task>/route-audit/）。
- 一致性抽查（docs/standards/orchestration/routing-matrix.md 第4节规则表）：4 条 MUST 的执行要求与核验方法（含"UNROUTED 或未记录例外不得宣布交付""结果留 .artifacts/agent-system/<task>/route-audit/"）与文档表述一致，无编造。
- 判定：PASS。

### 检查项 2：DISPATCH-01 收窄表述

- 预期：含 SPEC-AGENT-DISPATCH-01 收窄为"QUICK + 主控写域"、单元选择以路由矩阵为准。
- 实际证据：文档写明"SPEC-AGENT-DISPATCH 升版 1.1.0：SPEC-AGENT-DISPATCH-01 收窄主控自做为'QUICK + 交付全部落在主控写域'，单元选择一律以 SPEC-ROUTING-MATRIX 为准"。
- 一致性抽查（docs/standards/orchestration/agent-dispatch.md）：frontmatter version=1.1.0；第4节 DISPATCH-01 原文"按任务所需交付物选择单元，单元选择以 SPEC-ROUTING-MATRIX 路由矩阵为准；主控自做仅限QUICK且交付全部落在主控写域"；第9节版本段记录 1.1.0 收窄沿革。与文档表述一致。
- 判定：PASS。

### 检查项 3：关键决定（批准口径与主控窄域）

- 预期：含 ADV-12-APPROVAL-20261121-ROUTE 批准口径与主控写域窄域扩展。
- 实际证据：文档"关键决定"节引用批准口径 ADV-12-APPROVAL-20261121-ROUTE（登记于 docs/agents/approvals/ADV-12-approved.json scope 段"路由治理扩展"），并列出主控写域三个窄域条目（docs/standards/*.json、docs/standards/README.md、AGENTS.md）。
- 一致性抽查：
  - docs/agents/approvals/ADV-12-approved.json scope 段实际包含："2026-11-21 路由治理扩展：新增 SPEC-ROUTING-MATRIX（1项4条），修订 SPEC-AGENT-DISPATCH-01 并升版1.1.0，新增 route-audit 审计命令（批准记录 ADV-12-APPROVAL-20261121-ROUTE）"。与文档一致。
  - agents/registry.json main_orchestrator.write 实际列表：docs/agents/**、agents/**、references/**、.agents/**、docs/standards/orchestration/**、docs/standards/*.json、docs/standards/README.md、AGENTS.md。窄域三条目属实。
  - 附加抽查（catalog 摘要口径）：docs/standards/catalog.json 中 SPEC-ROUTING-MATRIX 内嵌 approval.sha256 = e91124877d29c10444d97c51e6ad280ff818a26b41bbfef9a6bc9da36c67dc6f，与 docs/standards/orchestration/routing-matrix.md 文件 SHA256 计算值完全相等，验证了文档"catalog 内嵌值等于规范 markdown 文件摘要"的表述。
- 判定：PASS。

### 检查项 4：易错点附证据相对路径

- 预期：易错点均附证据文件相对路径。
- 实际证据："易错点"节 5 条，分别引用 docs/standards/catalog.json、.agents/tools/validate_design.py、docs/agents/approvals/ADV-12-approved.json assets 段、.agents/tools/route_audit.py --help、references/commands.md、docs/notes/agent-experience/ 目录、agents/tasks/LOCAL-ROUTE-EXPWRITE.json。逐项 Test-Path 核验：全部存在。
- 一致性抽查（references/commands.md route-audit 段）：判定口径 MAPPED=唯一归属且执行者一致、UNROUTED（无归属）/MULTI（跨写域未拆分）/EXECUTOR-MISMATCH 必须先修复、SELF-DONE 例外逐条登记理由，与文档"核心结论"及易错点第4条一致；route_audit.py --help 实测确认 --files 接收 JSON 数组文件、--executed-by 为单元 id、--self-done 可重复传参。
- 判定：PASS。

### 检查项 5：文件链接

- 预期：含相关文件链接。
- 实际证据："相关文件"节列出 7 个相对链接（../../../ 前缀自 docs/notes/agent-experience/ 解析至仓库根），目标文件逐一存在。
- 判定：PASS。

## AC-EXP6-2：README 索引表

### 检查项 1：新增 07 行

- 预期：索引表新增 07 行（主题：路由治理；何时查阅：派发单元或自查路由归属前）。
- 实际证据：docs/notes/agent-experience/README.md 文件索引表含行"07-routing-governance.md | 路由治理 | 派发单元或自查路由归属前"；rg 计数 07-routing-governance 在 README 出现 1 次。
- 判定：PASS。

### 检查项 2：其他行未被破坏

- 预期：不改动其他行，不建第二索引。
- 实际证据：README 索引表保留 01～05 行且主题、查阅时机文案与既有经验库口径一致；"文件索引"字样仅 README 存在（rg -l 仅命中 README.md），未发现第二索引；06-exec-output-channel.md 未登记索引为已知现状（另一线程产物），按任务指示不计入本任务失败项。
- 判定：PASS。

## route-audit 独立复跑

- 输入清单：.artifacts/agent-system/route-audit/LOCAL-ROUTE-EXPWRITE-files.json（内容为两份交付文件的 JSON 数组）。
- 命令：py -3 .agents/tools/route_audit.py --files .artifacts/agent-system/route-audit/LOCAL-ROUTE-EXPWRITE-files.json --executed-by tech_writer
- 实际退出码：0
- 输出摘要：files=2, violations=0；07-routing-governance.md → MAPPED, owners=[tech_writer]；README.md → MAPPED, owners=[tech_writer]。
- 判定：PASS（符合 AC-ACC-2：两文件 MAPPED 归 tech_writer，退出码已记录）。

## 结论与遗留

- AC-EXP6-1：PASS；AC-EXP6-2：PASS；route-audit 复跑：PASS（退出码 0）。
- 总体判定：PASS。
- 遗留（非本任务失败项）：06-exec-output-channel.md 尚未登记进 README 索引表，属另一线程已知现状，需后续任务按既有约定补登。
