# 任务上下文：ADV-44 未覆盖分区补判（v1 08-devops 其余 / 15-domain-engineering / 17-delivery 其余）

- 日期：2026-11-21；执行单元：/root/adv44_uncovered_partitions；execution_mode：STANDARD。
- 来源：ADV-34 交叉发现与主控补建单（父 Epic ADV-27）；第一轮基线 docs/agents/v1-docs-absorption/README.md 第 2 节（08-devops 仅 MONITORING/INCIDENT 进 SC-004；15 与 17 分区整区未逐份复核）。

## goal

对 v1 docs 三个分区中第一轮未逐份复核的 10 份文件逐份判定去向（吸收 / 仍参考 / 不迁移），登记真实增量候选并给出建议归属；若存在完整规范级增量，起草 DRAFT 提案（提案头 + 九项结构）。v2 已批准规范零修改；只出 DRAFT。

## AC

1. 输入文件与 ADV-34 登记一致：10 份 = 08-devops 3 份 + 15-domain-engineering 3 份 + 17-delivery-and-enablement 2 份；目录实况中已判定文件（MONITORING/INCIDENT_MANAGEMENT、SECOPS）在报告说明但不在本单 10 份口径内。
2. 每份判定含理由与 v2 现有规范增量对照；对照基线：docs/standards/catalog.json（v1.4.1，70 份）、docs/quality/DECISIONS.md、AGENTS.md 技术栈基线与 docs/agents/STANDARDS-CHANGE.md。
3. 增量候选逐条登记编号并标注建议归属与承接方式；与 7 份 DRAFT 提案（ADV-28~32、ADV-29 三份）逐条查重无重复立项。
4. 完整规范级增量走 DRAFT 提案（提案头 + 九项结构）；仅单条弱增量登记候选，不硬凑立项。
5. v1 环境绑定（26/29 服务器、EasyVQD、SM4 管线、具体 IP/表名/路径）全部剥离或标注剥离方式，可迁移规则保留。
6. 不修改任何 APPROVED 规范；不触碰他人目录（adv-28~34、主控 context.md）；不写 memory/；不操作 Jira；不做 git 写操作；v1 仓库严格只读。
7. 自测 py -3 .agents/tools/verify_agents.py，如实记录退出码与失败归属。

## 输入摘要

- v1 源清单（dir 实测 11 份）：docs/08-devops 实有 5 份（CI_CD、DEPLOYMENT、DOCKER_K8S + 第一轮已吸收的 MONITORING、INCIDENT_MANAGEMENT）；docs/15-domain-engineering 实有 3 份（BUSINESS_ANALYSIS、DOMAIN_MODELING、RBAC_AND_DATA_PERMISSION，无额外文件）；docs/17-delivery-and-enablement 实有 3 份（FIELD_DELIVERY_AND_PRIVATE_DEPLOY、TECHNICAL_WRITING_AND_API_DOCS + ADV-31 已判定的 SECOPS_AND_THREAT_MODELING）。本单判定对象为其中 10 份未覆盖文件。
- 10 份全文逐份读取；v2 对照按域逐份抽读 catalog.json 规则全文（orchestration 5 份、product 4 份、architecture 2 份、api 1 份、backend 5 份、deployment 6 份、documentation 4 份、testing 2 份、security 3 份、data-warehouse 2 份）与关联领域总则。
- 同轮提案查重：ADV-28-SC-001（AIG 15 条）、ADV-30-SC-001（PTF 8 条）、ADV-31-SC-001（SGO 3 条）、ADV-32-SC-001（RC 6 条）、ADV-29 三份提案（SPEC-DESIGN-CHARTING 7 条、DW-15/16、ISF-10）。
- 仓库现状：docs/agents/v1-docs-absorption-round2/ 存在 adv-28~34 他人产物，未触碰；工作区存在他人进行中改动，本单未涉。

## 执行模式

STANDARD：逐份读原文 → catalog 规则级对照 → 逐份判定 → 候选登记 → DRAFT 提案起草 → verify 自测。

## 未决点

1. 候选与提案 ADV-44-SC-001 的最终立项、编号去重与归属确认由主控统一收口。
2. PRD-02（菜单/权限种子四件套）与 PRD-03（需求追踪矩阵五态）的弱增量按 ADV-33 对 01-product/PRODUCT_REQUIREMENTS 的同构条款判定（不迁移）处理；若主控在 product 域路线图中需要该模式，应与 C1（口径登记模式）合并评估，避免同一分区两个单对同一条款给出冲突结论。
3. VUE-05 图表实例销毁弱增量与已入 DRAFT 的 SPEC-DESIGN-CHARTING-05（实例监听重绘与销毁）查重后无实质重复；若主控维持 charting 提案原文本，建议在正文补一句 dispose 时序说明，随提案评审一并处理。
4. 吸收判定条款与既生效规则的引用交叉（如 SPEC-DATA-ACCESS-03 与 DDD-02 分页上限同管查询边界）需在提案 REVIEW 阶段由域 owner 确认「同一现象多约束取更严者」的表述。
