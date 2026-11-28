---
id: STD-DATA-WAREHOUSE
status: APPROVED
content_status: COMPLETE
version: 1.0.3
owner: data_engineer
---

# 数据仓库领域总则

## 1. 目的和适用范围

数仓分层、指标口径、数据质量、同步物化与 BI 语义层。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本规范领域由 Bean 批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 数仓分层建模 | `docs/standards/data-warehouse/data-warehouse.md` | ods/dwd/dws/mat 分层与分区 |
| 数据字典登记 | `docs/standards/data-warehouse/data-dictionary.md` | DICTIONARY.md 单一事实源 |

## 2. 适用技术栈与事实源

MySQL 8.4.8 与 Doris（服务端版本在接入时于部署配置登记）；AGENTS.md、docs/quality/DECISIONS.md 与本领域细则为事实源。数据字典属本领域管辖资产（Bean 指定），登记于 docs/architecture/data/。

## 3. 设计原则

BI 图表不直连源库业务表写复杂实时 JOIN，分析资产经分层加工；同指标全站唯一口径；同步幂等可重跑；出口权限服务端强制。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DATA-WAREHOUSE-01 | 数仓四层划分与命名，贴源层禁止直接供前端图表查询 | 分层命名与查询来源核对 |
| SPEC-DATA-WAREHOUSE-02 | 跨引擎字段长度与类型映射按字符数与字节数差异预留，禁止大字段无裁剪映射高基数键列 | 字段映射审查 |
| SPEC-DATA-WAREHOUSE-03 | 物化表时间分区加动态淘汰，分桶键高基数，禁止按枚举状态列分桶 | 分区分桶设计审查 |
| SPEC-DATA-WAREHOUSE-04 | 指标三元组口径登记，同指标全站复用同一数据集或计算 SQL | 口径登记表唯一性检查 |
| SPEC-DATA-WAREHOUSE-05 | 核心作业配套数据质量四维探针，异常告警并阻断下游刷新 | 探针规则与告警记录 |
| SPEC-DATA-WAREHOUSE-06 | 批量任务按分区幂等重跑，禁止盲目追加 | 重跑测试行数一致 |
| SPEC-DATA-WAREHOUSE-07 | 同步作业命名唯一，同表双作业禁止，启停走带锁入口 | 作业登记与启停记录核对 |
| SPEC-DATA-WAREHOUSE-08 | 重 IO 任务评估写入压力错峰执行，同步链路停用按断环顺序操作并核验零复活 | 变更窗口与操作记录 |
| SPEC-DATA-WAREHOUSE-09 | 数据分类分级保护与出参最小化，服务端义务 | 分类矩阵与接口出参审查 |
| SPEC-DATA-WAREHOUSE-10 | 数据集物化任务登记血缘；清理走备份、可复刻脚本、引用检查、计数核对四步 | 血缘登记与清理操作记录 |
| SPEC-DATA-WAREHOUSE-11 | BI 分享与发布 API 出口执行行列权限，分享密码不进 URL，令牌加盐摘要存储 | 分享链接与发布端点权限测试 |
| SPEC-DATA-WAREHOUSE-12 | BI 筛选器明确作用域，变更防抖刷新保持卡片级加载态，联动下钻提供返回或重置入口 | 筛选联动走查 |
| SPEC-DATA-WAREHOUSE-13 | 图表类型接入三处同步（编辑器配置、共用渲染、查看页兼容）；BI 编辑器大文件为受控债务禁止新增业务逻辑 | 三处同步检查与文件行数趋势 |
| SPEC-DATA-WAREHOUSE-14 | 数据字典集中登记于本角色目录，表、字段、枚举、指标口径与血缘可追溯；其他角色引用字典以登记版本为准 | 字典登记完整性与引用一致性检查 |
| SPEC-DATA-DICTIONARY-01 | 字典单一事实源 docs/architecture/data/DICTIONARY.md，含表清单、列定义、引用关系、枚举值域、数据分级与版本号 | 文件位置与结构核对；副本扫描 |
| SPEC-DATA-DICTIONARY-02 | 新功能或历史功能嵌入涉及表字段变化时字典先于实现更新，存量缺失登记在嵌入任务内补齐 | DDL/实体变更伴随字典 diff |
| SPEC-DATA-DICTIONARY-03 | 跨表引用登记子表.列→父表.列、基数、NULL/哨兵值语义与孤儿校验结果 | 引用关系清单与校验 SQL 对照 |
| SPEC-DATA-DICTIONARY-04 | information_schema 与字典比对一致，不一致即 BLOCKED | 比对命令输出存档 |
| SPEC-DATA-DICTIONARY-05 | 枚举列登记全部取值与哨兵值语义；字典值域为登记权威 | 枚举清单与代码/DDL 对照 |
| SPEC-DATA-DICTIONARY-06 | 弱引用（跨域对象引用、ref_type+ref_id）逐条登记目标、语义与治理方式 | 弱引用清单完整性检查 |
| SPEC-DATA-DICTIONARY-07 | 存量逻辑外键补强分级并季度复核收敛，首轮以分级评估为前置 | 补强清单与复核记录 |
| SPEC-DATA-DICTIONARY-08 | 字典变更走规范评审递增版本；漂移缺陷登记版本记录区并走 ADV Jira / Notion | 版本记录与评审记录 |

## 5. 推荐实施顺序与依赖

先读任务包、源库结构、本领域细则与正式质量决策；数仓设计先分层再命名再登记血缘；指标先登记口径再写 SQL；同步作业先评估质量探针与重跑方案再接入带锁启停；模型变更先改字典再改实现。独立细则：[数据仓库与 BI 规范](data-warehouse.md)：14 条规则，data_engineer，architecture-design；[数据字典登记规范](data-dictionary.md)：8 条规则，data_engineer，architecture-design。

## 6. 禁止事项与例外

禁止图表直连源库多表实时 JOIN；禁止同指标多口径；禁止盲目追加式重跑；禁止无备份删除；禁止分享密码进 URL。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：BI 趋势看板读汇总层，指标口径登记三元组，物化表按日分区幂等重跑。

反例：图表直连业务库多表实时 JOIN；同一指标两个看板各自写 SQL；重跑后数据翻倍；分享密码拼在 URL 参数。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。命令 ID：system-verify。分层、口径、质量探针、重跑、权限证据入 .artifacts/agent-system/<task>/data-warehouse/。可判定验收：13 条规则逐条有设计或执行证据。

## 9. 版本、评审及维护

1.0.0 · 2026-11-21 · APPROVED · Bean 批准新领域并入 v2；同日批准数据字典治理细则 SPEC-DATA-DICTIONARY（批准记录 scope 含数据字典治理扩展，见 docs/agents/approvals/ADV-12-approved.json）。关联：SPEC-DATABASE-DESIGN（源库建模）、SPEC-DBA-OPERATIONS（源库运维）、SPEC-INTERACTION-STATE-FEEDBACK（BI 加载反馈）、SPEC-DATA-SECURITY（数据分级）。
