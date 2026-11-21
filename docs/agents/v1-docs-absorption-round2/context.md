# 任务上下文：v1 文档第二轮吸收（Jira 归口建立）

- 日期：2026-11-21；执行者：main_orchestrator（/root 主控）；execution_mode：QUICK（仅建立追踪结构，无业务实现改动）。
- goal：Bean 指出 ADV-12 轮对 v1 文档学习不全（大量分区停留在「参考 / 待决 C 级候选」，未逐份复核）。本轮按 docs/agents/jira-sync/RULES.md 建 Epic 归口，并按方向拆任务。

## Jira 变更记录（cloudId a2a12af0-0e85-4c0d-b937-68897004320a）

| 变更 | 对象 | 结果 |
| --- | --- | --- |
| 新建 Epic | ADV-27「V1 文档全面吸收（第二轮）：按方向补齐项目资料与规范增量」 | OK |
| 新建任务（挂 ADV-27） | ADV-28 架构与集成（v1 13-architecture-and-integration 逐份复核） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-29 图表与可视化设计（02-design CHART_DESIGN 与 DATA_VIZ 残留） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-30 性能测试（PERFORMANCE_TEST 复核与 SPEC-PERFORMANCE-TESTING 评估） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-31 安全补充吸收（SECOPS 威胁建模） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-32 发布与配置管理（16-project-and-delivery） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-33 参考分区逐份复核（00/01/04/05/07/09/10/11） | OK，待办 |
| 新建任务（挂 ADV-27） | ADV-34 执行资产模板迁移评估（templates 12 份） | OK，待办 |
| JQL 复核 | parent = ADV-27 命中 ADV-28~34 共 7 条 | OK |

## 拆分依据

docs/agents/v1-docs-absorption/README.md 第 2 节分区去向判定：5 个待决 C 级候选方向各立一单（ADV-28~32）；分区级「参考/不迁移」的 8 个分区合并逐份复核一单（ADV-33）；templates 12 份执行资产单独评估（ADV-34）。第一轮已吸收并生效的 4 份提案（SC-001~004）与安全规范不在本轮范围。

## 各单共同约束（已写入 Jira 描述）

1. 逐份复核优先于分区级判定；「参考」分区也要给逐份去向。
2. 只提案不直改：v2 APPROVED 规范修改一律走 STANDARDS-CHANGE（DRAFT → REVIEW → Bean 批准）。
3. 剥离 v1 环境绑定（26/29 服务器、EasyVQD、IP/表名/脚本路径），保留可迁移工程规则。
4. 产物落 docs/agents/ 对应任务目录；verify_agents.py 通过；完成按 RULES.md 回写状态并留 commit/文件规模证据。

## 输入摘要

- 仓库现状：git status 存在他人进行中改动（.codex/hooks/policy_guard.mjs、ADV-16-EXPSYNC、adv-25、jira-sync 等），本轮未触碰。
- 远端：Jira ADV 项目，Epic 类型「大型工作」、任务类型「任務」；创建与 JQL 复核均成功，无游离单。

## 未决点与后续

- ADV-28~34 逐单开工时各建 docs/agents/&lt;task&gt;/context.md 并指定唯一写者；评审通过的提案合入仍需 Bean 批准。
- 本轮仅建单，不启动子 Agent 执行；执行调度待 Bean 排期或明确指令。

## 执行收口（2026-11-21 补记）

ADV-28~34 七个方向已全部执行完毕（四个并行子代理 + 三个并行子代理 + ADV-34 由主控接手）。产物统一落 docs/agents/v1-docs-absorption-round2/ 各 adv-xx/ 目录。

| 任务 | 执行者 | 判定规模 | DRAFT 提案 |
| --- | --- | --- | --- |
| ADV-28 | adv28_arch_integration | 4 份文件 19 条款 | SPEC-ARCH-INTEGRATION-GOVERNANCE 15 条（architecture 域） |
| ADV-29 | adv29_chart_viz | 10 条款 | SPEC-DESIGN-CHARTING 7 条（design-system）；DW-15/16 增补（data-warehouse 1.1.0）；ISF-10 增补（interaction 1.1.0） |
| ADV-30 | adv30_perf_testing | 单文件 4 条款 | SPEC-PERFORMANCE-TESTING 8 条（performance 域） |
| ADV-31 | adv31_secops_threatmodel | SOP-01~03 | SPEC-SECURITY-GOVERNANCE 3 条（security 域）；威胁建模模板并入 ADV-34 候选包 |
| ADV-32 | adv32_release_config | 3 份文件 12 条款 | SPEC-RELEASE-CONFIG-MANAGEMENT 6 条（orchestration 域） |
| ADV-33 | adv33_reference_partitions | 8 分区 49 份 | 无完整提案；候选 C1~C7（含 BUSINESS_RULES 复核修正为模式级吸收） |
| ADV-34 | 主控接手（原子代理 stale host 卡死，Bean 确认后中断） | 12 份模板 | 候选包 10 改写 / 2 不迁移；交叉发现 10 份未覆盖文件 |
| ADV-44 | adv44_uncovered_partitions | 10 份补判（8 判定行：吸收 5 / 部分吸收 2 / 仍参考 2 / 不迁移 1） | ADV-44-SC-001 一提案多标准 DRAFT（SPEC-BUSINESS-ANALYSIS 4 条、SPEC-DOMAIN-MODELING 3 条、SPEC-RBAC-ENGINEERING 3 条、SPEC-API-DOC-RELEASE-NOTES 3 条、SPEC-RELEASE-CONFIG-MANAGEMENT 增补 RC-07~11）；候选 C8~C10 暂缓；与既有 7 份提案查重无重复 |

- 交叉发现归口：未覆盖分区补判已建 ADV-44（挂本 Epic，10 份：08-devops 其余 3、15-domain-engineering 3、17-delivery 其余 2）。
- Jira 证据评论已逐单补写；全部任务保持待办，提案经 owner 复核 + Bean 批准前不关闭。
- verify_agents.py 基线在并行批次期间波动（1583~1607 PASS；主控收尾运行 1614 项 10 失败，失败项全部归属他人进行中的未提交改动：standards README/catalog/index、orchestration 细则、.agents/tools/validate_design.py 及 STD-ORCHESTRATION 摘要，无本轮产物路径）。
- 全程未做 git 写操作；工作区为未提交状态，等待 Bean 授权提交。
- Bean 2026-11-21 指示「按你建议做，做完提交到git」：ADV-44 执行 + 本地提交均获授权。Jira 整改：ADV-27~34、ADV-44 补 assignee（TM09，创建者本人）；ADV-44 开工流转「进行中」；8 条证据评论补发成功。提交范围仅 docs/agents/v1-docs-absorption-round2/（26 份文件）；memory/INDEX.md 与 doc-three-way-split.md 为其他会话进行中改动，不入本次提交，memory 写回待其落定后补登记。
