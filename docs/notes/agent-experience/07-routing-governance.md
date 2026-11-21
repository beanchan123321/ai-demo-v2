# 路由治理与审计闭环

最近更新：2026-11-21

一句话摘要：路由矩阵规范（SPEC-ROUTING-MATRIX）落地后，"专业的事给专业的单元做"有了可机械核对的规则：交付文件先按写域归属唯一单元，主控自做收窄为 QUICK+主控写域，交付前逐文件跑 route-audit 形成审计闭环。

## 核心结论

- SPEC-ROUTING-MATRIX（1.0.0，docs/standards/orchestration/routing-matrix.md）共 4 条 MUST：
  1. SPEC-ROUTING-MATRIX-01：每个交付文件先以 agents/registry.json 写域归属唯一责任单元（跨写域拆分交付），再按矩阵选执行者；route-audit 结果无 UNROUTED。
  2. SPEC-ROUTING-MATRIX-02：委派先落任务包 JSON（目标单元、具体写域、AC、verify），无任务包不得 spawn 执行单元。
  3. SPEC-ROUTING-MATRIX-03：主控自做仅限 QUICK 且交付全部落在主控写域（以 registry 当前记载为准）；STANDARD 及以上涉他单元写域必须派发，例外记规则ID、理由并交独立复核。
  4. SPEC-ROUTING-MATRIX-04：交付前对每个交付文件运行 route-audit，反查写域归属与实际执行者；UNROUTED 或未记例外不得宣布交付，结果留 .artifacts/agent-system/<task>/route-audit/。
- SPEC-AGENT-DISPATCH 升版 1.1.0：SPEC-AGENT-DISPATCH-01 收窄主控自做为"QUICK + 交付全部落在主控写域"，单元选择一律以 SPEC-ROUTING-MATRIX 为准（docs/standards/orchestration/agent-dispatch.md 第4节与版本段）。
- route-audit 判定口径（references/commands.md route-audit 段）：MAPPED=唯一归属且执行者一致；MULTI=跨写域需拆分；UNROUTED=未归属即违规；SELF-DONE=主控做了他单元写域文件，须用 --self-done 逐条登记。
- 主控写域（agents/registry.json main_orchestrator.write）：docs/agents/**、agents/**、references/**、.agents/**、docs/standards/orchestration/**、docs/standards/*.json、docs/standards/README.md、AGENTS.md。本篇（docs/notes/** → tech_writer）即按 01/03 派发的执行样本。

## 关键决定

- 批准口径 ADV-12-APPROVAL-20261121-ROUTE（Bean 批准，登记于 docs/agents/approvals/ADV-12-approved.json scope 段"路由治理扩展"）：新增 SPEC-ROUTING-MATRIX（1项4条）、修订 SPEC-AGENT-DISPATCH-01（升版 1.1.0）、新增 route-audit 审计命令、主控自做收窄为 QUICK+主控写域。
- 主控写域新增 docs/standards/*.json、docs/standards/README.md、AGENTS.md 三个窄域条目，用于支撑目录级注册表维护：catalog.json/index.json 是规范注册表、standards README.md 是领域总则入口，随每次规范批准同步更新，AGENTS.md 是项目级指令与批准口径落点；领域规范正文仍归各单元写域，主控只维护注册表与入口层。
- 经验库落位 docs/notes/agent-experience/（tech_writer 写域含 docs/notes/**）沿用 AC-EXP-2 决定；路由矩阵第5节"用户文档、经验库、文档治理 → tech_writer"与此互证。

## 易错点

- catalog 内嵌 approval.sha256 必须指向对应规范文件自身：docs/standards/catalog.json 的 specifications[].approval.sha256 校验的是该规范 markdown 的内容摘要（如 SPEC-ROUTING-MATRIX 条目内嵌值等于 docs/standards/orchestration/routing-matrix.md 的文件摘要），不是批准记录文件的摘要；指错对象会在 verify_agents 的 approval digest 检查失败（证据：docs/standards/catalog.json、.agents/tools/validate_design.py）。
- 批准记录 assets 需含全部批准文件：verify_agents 逐条核对 assets 的 sha256，且各单元 config/manual、规范 file、workflow file/guide 等引用都必须能在 assets 中找到，漏登记一个文件整批校验失败（证据：docs/agents/approvals/ADV-12-approved.json assets 段、.agents/tools/validate_design.py）。
- 并行线程改公共注册表文件后会摘要链式失效：assets 摘要基于文件内容，catalog 内嵌 sha256、规范文件自身、assets 绑定值三方必须相等；任何并行改动 assets 覆盖的公共文件（如 agents/registry.json、references/commands.md、docs/standards/**）都会链式失败，修复必须重新登记批准资产，不能只补一处（证据：docs/agents/approvals/ADV-12-approved.json、docs/standards/catalog.json、.agents/tools/validate_design.py）。
- route-audit 的 --files 接收"JSON 数组文件"而非命令行路径列表，执行者用单元 id（如 tech_writer）而非显示名；SELF-DONE 例外必须用 --self-done 显式登记（可重复传参），理由与复核记录另行留档（证据：.agents/tools/route_audit.py --help、references/commands.md）。
- 经验库编号存在并行冲突面：本篇原拟 06 落名，但另一线程先落了 06-exec-output-channel.md（尚未登记 README 索引），主控统一编号后本篇改号 07 落名；新主题篇落名前先核对目录现有编号并与主控对齐，不自行抢号（证据：docs/notes/agent-experience/ 目录、agents/tasks/LOCAL-ROUTE-EXPWRITE.json）。

## 相关文件

- [docs/standards/orchestration/routing-matrix.md](../../../docs/standards/orchestration/routing-matrix.md)
- [docs/standards/orchestration/agent-dispatch.md](../../../docs/standards/orchestration/agent-dispatch.md)
- [agents/registry.json](../../../agents/registry.json)
- [.agents/tools/route_audit.py](../../../.agents/tools/route_audit.py)
- [references/commands.md](../../../references/commands.md)
- [docs/agents/approvals/ADV-12-approved.json](../../../docs/agents/approvals/ADV-12-approved.json)
- [docs/standards/catalog.json](../../../docs/standards/catalog.json)

来源批次：LOCAL-ROUTE-EXPWRITE（2026-11-21，tech_writer 整理；本篇未独立复核）。
