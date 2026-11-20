---
proposal_id: ADV-12-SC-003
status: DRAFT
source_agent: main_orchestrator
task_id: ADV-12
standard_id: SPEC-DATA-WAREHOUSE
kind: 新增规范与新领域 data-warehouse（owner 建议新增 Agent data_engineer，过渡期 solution_architect）
current_version: 无（全新领域）
source_docs: v1 docs/06-data-ai/DATA_ENGINEERING_STANDARDS.md（DE）、DATA_SYNC.md（SYN）、DATA_GOVERNANCE.md（DGO）、12-dba/DBA_MODELING_STANDARDS.md（DBM-04/05）、04-frontend/BI_EDITOR.md（BIE-03/04）、03-interaction/DATA_VIZ_INTERACTION.md（VIX-01/02）
problem: v2 无数据仓库与 BI 领域规范；Bean 已确认 Doris/BI/数仓为 v2 后期规划，数仓分层、指标口径、DQC、同步幂等、BI 出口权限是成体系的岗位知识，v1 已有完整条款可迁移。
evidence: v1 DE-01/02/03/04、SYN-01/02/03/04/05、DGO-01/02/06/07、DBM-04/05、BIE-03/04、VIX-01/02 原文条款（2026-11-20 抽读核验）。
impact: 新增 data-warehouse 领域与规范文件；catalog/index 扩展；建议新增 data_engineer Agent 承接（另行批准）；solution_architect 与 vue_developer 部分条款协作执行。
verification: 数仓分层命名核对；指标口径登记表唯一性检查；DQC 探针结果；BI 出口权限测试。
migration: 批准后创建 docs/standards/data-warehouse/（STANDARD.md 与 data-warehouse.md），更新 catalog/index 与批准记录；Agent 配置随 data_engineer 批准另行落地。
owner_review: 待 solution_architect 复核（owner 待定）
approval: null
---

# 候选正文：数据仓库与 BI 规范（DRAFT 1.0.0）

---
id: SPEC-DATA-WAREHOUSE
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: data_engineer（过渡期 solution_architect）
---

# 数据仓库与 BI 规范

## 1. 目的和适用范围

数仓分层建模、统一指标口径、数据质量探针、同步物化链路、BI 语义层与数据出口权限。触发：数仓建模、新增数据集或物化表、同步作业、BI 图表接入、对外数据出口。责任单元：data_engineer（过渡期 solution_architect）；协作：java_developer、vue_developer、ui_ux_designer、security_engineer。

输入：源库表结构、业务指标清单、看板需求、同步方案。

输出：分层建模设计、指标口径登记表、DQC 规则、同步作业配置、BI 出口权限清单。

## 2. 适用技术栈与事实源

MySQL 8.4.8 与 Doris（技术栈基线已含 Milvus/Elasticsearch，Doris 服务端版本待接入时在根 pom 或部署配置登记）。v1 的 Doris 静态 IP、Stream Load 凭据名、具体脚本路径不迁移；凭据存在性按环境配置规范登记。

## 3. 设计原则

BI 图表不直连多张源库业务表写复杂实时 JOIN，分析资产经分层加工；同指标全站唯一口径；同步幂等可重跑；出口权限服务端强制。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-WAREHOUSE-01 | MUST | 数仓四层划分：ODS 贴源（ods_ 前缀）、DWD 明细（dwd_）、DWS 汇总（dws_）、ADS/物化应用（mat_/ads_）；ODS 禁止直接供前端图表查询 | 分层命名与查询来源核对 |
| SPEC-DATA-WAREHOUSE-02 | MUST | MySQL 与 Doris 字符串长度按字符数与字节数差异映射（Doris 按 UTF-8 字节预留充足余量），禁止 JSON/TEXT 无裁剪直接映射为高基数 Key 列 | 跨引擎字段映射审查 |
| SPEC-DATA-WAREHOUSE-03 | MUST | Doris 物化表按时间列 RANGE 分区配动态淘汰，分桶键选高基数高频聚合列，禁止按枚举状态列分桶；单 Tablet 控制在合理区间 | 分区分桶设计审查 |
| SPEC-DATA-WAREHOUSE-04 | MUST | 指标以原子指标、时间周期、修饰词三元组登记口径；同指标全站复用同一数据集或计算 SQL，禁止各图表自写近似 SQL | 指标口径登记表唯一性检查 |
| SPEC-DATA-WAREHOUSE-05 | MUST | 核心同步与物化作业配套 DQC 四维探针（完整性/及时性/唯一性/有效性），异常告警并阻断下游刷新 | DQC 规则与告警记录 |
| SPEC-DATA-WAREHOUSE-06 | MUST | 批量 ETL 与物化任务支持按分区幂等重跑（覆盖式写入），禁止盲目追加导致重跑翻倍 | 重跑测试：同分区两次执行行数一致 |
| SPEC-DATA-WAREHOUSE-07 | MUST | 同步作业 job.name 唯一；同表双作业禁止；作业启停走带锁入口，禁止绕锁直改状态 | 作业登记与启停记录核对 |
| SPEC-DATA-WAREHOUSE-08 | MUST | CDC initial 快照等重 IO 任务评估共享存储写入压力，错峰执行并获用户确认；同步链路停用按断环顺序操作并核验零复活 | 变更窗口与操作记录 |
| SPEC-DATA-WAREHOUSE-09 | MUST | 数据分类分级保护：凭据加密落库出参剥离、个人信息掩码、口令哈希存储；响应出参最小化属服务端义务 | 分类矩阵与接口出参审查 |
| SPEC-DATA-WAREHOUSE-10 | MUST | 新增数据集/物化表/CDC 任务登记归属与血缘（元数据与命名约定）；清理数据走备份、可复刻脚本、引用检查、计数核对四步，禁止无备份 DELETE | 血缘登记与清理操作记录 |
| SPEC-DATA-WAREHOUSE-11 | MUST | BI 分享与发布 API 出口执行行列权限；分享密码经 POST body 提交不进 URL；发布令牌加盐摘要存储 | 分享链接与发布端点权限测试 |
| SPEC-DATA-WAREHOUSE-12 | MUST | BI 看板筛选器明确作用域，变更后关联图表防抖刷新并保持卡片级加载态；联动下钻提供返回或重置入口 | 筛选联动走查 |
| SPEC-DATA-WAREHOUSE-13 | MUST | 图表类型接入三处同步（编辑器配置、共用渲染、查看页兼容），缺一处视为缺陷；BI 编辑器大文件为受控债务，禁止新增业务逻辑，新功能落子组件或共用模块 | 三处同步检查与文件行数趋势 |

## 5. 实施步骤与推荐做法

1. 数仓设计先分层再命名，登记血缘；指标先登记口径再写 SQL。
2. 同步作业先评估 DQC 与重跑方案，再接入带锁启停。
3. BI 图表接入走三处同步清单；对外出口先过权限审查。
4. 数据清理始终四步规程，备份先行。

## 6. 禁止事项、失败及例外

禁止 BI 图表直连源库业务表写复杂实时 JOIN；禁止同指标多口径；禁止盲目追加式重跑；禁止无备份 DELETE；禁止分享密码进 URL。失败处理按各规则核验方法执行；例外记录规则ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：BI 趋势看板读 DWS 汇总表，指标口径登记三元组，物化表按日分区幂等重跑。

反例：图表直连业务库多表实时 JOIN；同一「在线率」两个看板各自写 SQL；重跑后数据翻倍；分享密码拼在 URL 参数。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。分层/口径/DQC/重跑/权限证据入 .artifacts/agent-system/data-warehouse/。可判定验收：13 条规则逐条有设计或执行证据。

## 9. 版本、评审及维护

1.0.0 DRAFT · 来源 v1 DE/SYN/DGO/DBM/BIE/VIX 条款迁移（v1 环境绑定剥离）。新领域批准时同步决定 owner（建议 data_engineer）。关联：SPEC-DATABASE-DESIGN（源库建模）、SPEC-INTERACTION-STATE-FEEDBACK（BI 加载反馈，SC-001）。
