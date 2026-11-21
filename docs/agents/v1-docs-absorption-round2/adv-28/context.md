# ADV-28 任务包：v1 13-architecture-and-integration 逐份复核

- 日期：2026-11-21；执行单元：main_orchestrator 子任务（/root/adv28_arch_integration）；execution_mode：STANDARD（逐份复核 + 1 份 DRAFT 提案，产物限定单目录，无业务实现改动）。
- 父任务：ADV-27（Epic「V1 文档全面吸收（第二轮）」）；本单：ADV-28 架构与集成方向吸收。

## goal

对 v1 仓库 docs/13-architecture-and-integration 分区全部 4 份文件逐份复核，给出吸收 / 仍参考 / 不迁移的逐份去向判定、理由与来源条款编号；若存在真实增量，按 docs/agents/STANDARDS-CHANGE.md 九项结构起草 DRAFT 提案（候选正文完整），明确建议领域归属（architecture 或 api）。

## AC

- AC-1：分区内 4 份文件全部有逐份判定（去向 + 理由 + 来源条款编号），覆盖全部 19 个条款（DST-01~06、MIG-01~04、NET-01~04、INT-01~05），落 disposition.md。
- AC-2：判定对照 v2 现状：与 docs/standards/architecture/**、api/**、backend/transactions.md、security/code-security.md、deployment/docker.md、deployment/observability-operations.md 逐项核对交叠，无凭印象判定。
- AC-3：真实增量以 DRAFT 提案（提案头 + 九项结构候选正文完整）落本目录，明确建议领域归属，不修改任何 APPROVED 规范正文。
- AC-4：v1 环境绑定（26/29 服务器、EasyVQD、Doris 静态 IP、具体表名/任务类名/脚本路径/端口特批）已剥离，保留可迁移工程规则，事故背景压缩为一句话注记。
- AC-5：不做 git 写操作、不删除文件、不触碰本目录以外的他人文件；py -3 .agents/tools/verify_agents.py 通过（只读校验，退出码与输出记录于 disposition.md）。

## 输入摘要

- 源分区（v1，严格只读，4 份）：DISTRIBUTED_SYSTEMS.md（DST 6 条）、MIGRATION_AND_EVOLUTION.md（MIG 4 条）、NETWORK_AND_MEDIA_PROTOCOLS.md（NET 4 条）、THIRD_PARTY_INTEGRATION.md（INT 5 条），合计 19 条款。
- 分区级基线（docs/agents/v1-docs-absorption/README.md 第 2 节）：13-architecture-and-integration 判「B：分布式系统、第三方集成、迁移演进；待决 C 级候选；后续可为 architecture/api 域补提案」。
- v2 对照规范（APPROVED，逐份抽读）：SPEC-SYSTEM-ARCHITECTURE（8 条）、SPEC-TECHNOLOGY-SELECTION（8 条）、SPEC-API-DESIGN（8 条）、SPEC-TRANSACTIONS（8 条）、SPEC-CODE-SECURITY（15 条）、SPEC-DOCKER（8 条）、SPEC-OBSERVABILITY-OPERATIONS（8 条）。
- registry 归属：architecture 与 api 域 owner 均为 solution_architect（agents/registry.json）。
- 工作区：git status 存在他人进行中改动（.codex/hooks、adv-25、jira-sync、ADV-16-EXPSYNC 等），本单全部产物限定在 docs/agents/v1-docs-absorption-round2/adv-28/；主控的 docs/agents/v1-docs-absorption-round2/context.md 未触碰。

## 执行记录

- 2026-11-21：逐份读取 4 份源文件并条款清点（19 条）；对照 v2 七份规范核对交叠；产出 disposition.md 与 DRAFT 提案 ADV-28-SC-001；verify_agents.py 退出码与输出见 disposition.md 自测记录。

## 未决点

1. 提案编号 ADV-28-SC-001 为本单暂定编号，最终编号与目录登记由主控统一去重（ADV-29~34 并行提案可能产生同类编号）。
2. v1 NET 分区（网络/音视频/终端协议）环境绑定强，正文不迁移；若 v2 后期建立设备/终端接入域，NET-03 防抖与指数退避模式可作候选再评估。
3. 提案批准仍需域 owner 复核与 Bean 批准，方可写入 docs/standards/architecture/ 并更新 catalog/index。
