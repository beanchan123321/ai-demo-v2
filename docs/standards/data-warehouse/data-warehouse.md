---
id: SPEC-DATA-WAREHOUSE
status: APPROVED
content_status: COMPLETE
version: 1.2.0
owner: data_engineer
---

# 数据仓库与 BI 规范

规划对象：Data Engineering（新领域）；来源：v1 06-data-ai 三份细则（DE 数仓建模与指标/SYN 同步/DGO 治理）与 12-dba 跨引擎条款、BI 编辑器与可视化交互条款，经 Bean 明确批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。Bean 2026-11-22 会话指令：Doris 与 SeaTunnel 技术沿用，自本版起为已采用技术（原「后期规划」口径废止）。数据字典为本领域管辖资产（Bean 2026-11-21 指定），dw/bi 域登记见 docs/architecture/data/DICTIONARY.md 静态维护段。

## 1. 目的和适用范围

数仓分层建模、统一指标口径、数据质量探针、同步物化链路、BI 语义层与数据出口权限，以及数据字典登记。触发：数仓建模、新增数据集或物化表、同步作业、BI 图表接入、BI 看板多卡片健壮性与只读态边界、对外数据出口、数据字典变更。责任单元：data_engineer；协作：solution_architect、java_developer、vue_developer、security_engineer。

输入：源库表结构、业务指标清单、看板需求、同步方案、数据字典登记表。

输出：分层建模设计、指标口径登记表、DQC 规则、同步作业配置、BI 出口权限清单、数据字典登记。

## 2. 适用技术栈与事实源

MySQL 8.4.8 与 Doris（已采用，Bean 2026-11-22 指令）；同步引擎 SeaTunnel（已采用，工程模式见 docs/architecture/data/dw-bi-migration/SYNC.md）。v1 的静态 IP、凭据名、具体脚本路径不迁移；凭据存在性按环境配置规范登记。数据字典登记于 docs/architecture/data/（本角色写域），其他角色的数据文档变更经任务包协作。

## 3. 设计原则

BI 图表不直连多张源库业务表写复杂实时 JOIN，分析资产经分层加工；同指标全站唯一口径；同步幂等可重跑；出口权限服务端强制；数据字典单一事实源。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-WAREHOUSE-01 | MUST | 数仓四层划分：贴源层（ods 前缀）、明细层（dwd）、汇总层（dws）、应用物化层（mat/ads 前缀）；贴源层禁止直接供前端图表查询 | 分层命名与查询来源核对 |
| SPEC-DATA-WAREHOUSE-02 | MUST | 源库与 OLAP 引擎字段长度按字符数与字节数差异预留映射，禁止大字段无裁剪直接映射为高基数键列 | 跨引擎字段映射审查 |
| SPEC-DATA-WAREHOUSE-03 | MUST | 物化表按时间列范围分区配动态淘汰，分桶键选高基数高频聚合列，禁止按枚举状态列分桶 | 分区分桶设计审查 |
| SPEC-DATA-WAREHOUSE-04 | MUST | 指标以原子指标、时间周期、修饰词三元组登记口径；同指标全站复用同一数据集或计算 SQL，禁止各图表自写近似 SQL | 指标口径登记表唯一性检查 |
| SPEC-DATA-WAREHOUSE-05 | MUST | 核心同步与物化作业配套数据质量四维探针（完整性、及时性、唯一性、有效性），异常告警并阻断下游刷新 | 探针规则与告警记录 |
| SPEC-DATA-WAREHOUSE-06 | MUST | 批量任务支持按分区幂等重跑（覆盖式写入），禁止盲目追加导致重跑翻倍 | 重跑测试：同分区两次执行行数一致 |
| SPEC-DATA-WAREHOUSE-07 | MUST | 同步作业命名唯一，同表双作业禁止，启停走带锁入口，禁止绕锁直改状态 | 作业登记与启停记录核对 |
| SPEC-DATA-WAREHOUSE-08 | MUST | 初始快照等重 IO 任务评估写入压力错峰执行并获用户确认；同步链路停用按断环顺序操作并核验零复活 | 变更窗口与操作记录 |
| SPEC-DATA-WAREHOUSE-09 | MUST | 数据分类分级保护：凭据加密落库出参剥离、个人信息掩码、口令哈希存储；出参最小化属服务端义务 | 分类矩阵与接口出参审查 |
| SPEC-DATA-WAREHOUSE-10 | MUST | 数据集、物化表、同步任务登记归属与血缘；数据清理走备份、可复刻脚本、引用检查、计数核对四步，禁止无备份删除 | 血缘登记与清理操作记录 |
| SPEC-DATA-WAREHOUSE-11 | MUST | BI 分享与发布 API 出口执行行列权限；分享密码经请求体提交不进 URL；发布令牌加盐摘要存储 | 分享链接与发布端点权限测试 |
| SPEC-DATA-WAREHOUSE-12 | MUST | BI 看板筛选器明确作用域，变更后关联图表防抖刷新并保持卡片级加载态；联动下钻提供返回或重置入口 | 筛选联动走查 |
| SPEC-DATA-WAREHOUSE-13 | MUST | 图表类型接入三处同步（编辑器配置、共用渲染、查看页兼容），缺一处视为缺陷；BI 编辑器大文件为受控债务，禁止新增业务逻辑，新功能落子组件或共用模块 | 三处同步检查与文件行数趋势 |
| SPEC-DATA-WAREHOUSE-14 | MUST | 数据字典集中登记于本角色目录，表、字段、枚举、指标口径与血缘可追溯；其他角色引用字典时以登记版本为准，字典变更按规范变更流程评审 | 字典登记完整性与引用一致性检查 |
| SPEC-DATA-WAREHOUSE-15 | MUST | BI 看板只读查看态与编辑态有明确视觉边界：查看态隐藏全部编辑、拖拽、删除手柄；全屏模式提供悬浮退出入口并支持键盘退出；分享页密码校验失败给出友好重试提示，不裸抛异常 | 只读态手柄隐藏走查；全屏退出与键盘退出实测；密码失败重试提示检查 |
| SPEC-DATA-WAREHOUSE-16 | MUST | 多卡片看板卡片级故障隔离：单个图表卡片接口超时或异常仅在该卡片内展示局部错误与重试动作，严禁单卡片失败导致整个看板崩溃或白屏 | 注入单卡片超时/异常，验证其余卡片正常渲染且失败卡片可重试 |

## 5. 实施步骤与推荐做法

1. 数仓设计先分层再命名再登记血缘；指标先登记口径再写 SQL。
2. 数据字典随建模同步登记，模型变更先改字典再改实现。
3. 同步作业先评估质量探针与重跑方案，再接入带锁启停。
4. BI 图表接入走三处同步清单；对外出口先过权限审查。

## 6. 禁止事项、失败及例外

禁止 BI 图表直连源库业务表写复杂实时 JOIN；禁止同指标多口径；禁止盲目追加式重跑；禁止无备份删除；禁止分享密码进 URL；禁止绕过数据字典直接改模型。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：BI 趋势看板读汇总层，指标口径登记三元组，物化表按日分区幂等重跑，字典与模型同版本登记。

反例：图表直连业务库多表实时 JOIN；同一指标两个看板各自写 SQL；重跑后数据翻倍；模型加列字典未更新。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。分层、口径、探针、重跑、权限、字典证据入 .artifacts/agent-system/<task>/data-warehouse/。可判定验收：16 条规则逐条有设计或执行证据；字典与模型一致性抽查通过。

Workflow：docs/workflows/architecture-design.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.2.0 · 2026-11-22 · APPROVED · Bean 2026-11-22 会话指令：Doris/SeaTunnel 从「规划」改为「已采用」（技术沿用），同步登记 dw/bi 域数据字典（DICTIONARY.md 静态维护段，29 表）与 dw-bi-migration 链路文档；无规则条款增删，版本 +0.1。
1.1.0 · 2026-11-21 · APPROVED · ADV-29 增补 DW-15（BI 看板只读态边界）与 DW-16（卡片级故障隔离），批准 ADV-12-APPROVAL-20261121-R2；批准记录见 docs/agents/approvals/ADV-12-approved.json。
1.0.0 · 2026-11-21 · APPROVED · Bean 批准新领域并入 v2 并指定数据字典归本角色管辖（本会话明确指示）；批准记录见 docs/agents/approvals/ADV-12-approved.json。关联：SPEC-DATABASE-DESIGN（源库建模）、SPEC-DBA-OPERATIONS（源库运维）、SPEC-INTERACTION-STATE-FEEDBACK（BI 加载反馈）、SPEC-PROJECT-SECURITY-09（数据分类分级）。
