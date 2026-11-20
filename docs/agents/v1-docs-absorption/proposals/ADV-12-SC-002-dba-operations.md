---
proposal_id: ADV-12-SC-002
status: DRAFT
source_agent: main_orchestrator
task_id: ADV-12
standard_id: SPEC-DBA-OPERATIONS
kind: 新增规范（database 领域，owner solution_architect）
current_version: 无（领域新增细则；总则 SPEC-DATABASE-DESIGN 保持不变）
source_docs: v1 docs/12-dba/DBA_MODELING_STANDARDS.md（DBM）、DBA_INDEX_AND_SQL_TUNING.md（DBT）、DBA_CHANGE_AND_LOCKING.md（DBC）、DBA_BACKUP_AND_HA.md（DBH）
problem: v2 database 域只有设计视角 8 条（建模、迁移、授权），缺少索引设计红线、EXPLAIN 准入、锁治理、DDL 分级、备份恢复与连接池配置等运维视角细则；v2 进入真实数据接入阶段后这些是高频踩坑区。
evidence: v1 DBM-01/02/03、DBT-01/02/03/04/05、DBC-01/02/03、DBH-01/02/03 原文条款（2026-11-20 抽读核验）。
impact: solution_architect 建模评审与 java_developer SQL 实现各增一组可判定规则；不改变 v2 已批准规范正文。
verification: DDL 评审按分级表核对算法与窗口；EXPLAIN 结果入库；备份恢复演练记录；连接池配置与 max_connections 比对。
migration: 批准后写入 docs/standards/database/dba-operations.md，更新 catalog/index 与批准记录；database/STANDARD.md 增加引用行；无代码迁移。
owner_review: 待 solution_architect 复核
approval: null
---

# 候选正文：数据库运维规范（DRAFT 1.0.0）

---
id: SPEC-DBA-OPERATIONS
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 数据库运维规范

## 1. 目的和适用范围

MySQL 索引设计、SQL 调优、锁治理、DDL 变更分级、备份恢复与连接池基线。触发：新增或修改复杂查询、DDL 变更、备份策略调整、连接池调整。责任单元：solution_architect；执行涉及 java_developer、devops_engineer。

输入：表结构、查询清单、数据量级、变更申请。

输出：索引设计说明、EXPLAIN 记录、DDL 分级判定、备份策略与演练记录。

## 2. 适用技术栈与事实源

MySQL 8.4.8（AGENTS.md 技术栈基线）。v1 条款中的 Doris/SeaTunnel 环境细节不迁移，跨引擎内容归数据仓库规范（SC-003）。

## 3. 设计原则

索引与参数由真实查询与数据量级支撑；先测量再变更；破坏性操作始终用户授权。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DBA-OPERATIONS-01 | MUST | 业务表 InnoDB、utf8mb4，同库禁止混用排序规则；每表显式主键与注释，核心枚举列写全取值含义 | DDL 逐表核对 |
| SPEC-DBA-OPERATIONS-02 | MUST | 分布式实体主键优先无符号 BIGINT 趋势递增 ID，禁止随机 UUID 做聚簇主键；面向前端的长整型配套字符串序列化 | 主键类型与序列化配置核对 |
| SPEC-DBA-OPERATIONS-03 | MUST | 时间用 DATETIME，金额用 DECIMAL，布尔状态 TINYINT 非空默认；大字段（TEXT/JSON 超阈值）垂直拆分或从分页查询列剥离 | 类型审查与大字段分离检查 |
| SPEC-DBA-OPERATIONS-04 | MUST | 联合索引按最左前缀组织：等值高区分度在前，排序其次，范围最后；低区分度列不做前导；单表二级索引不超过 5 个，联合索引不超过 5 列，新增前查冗余 | 索引清单与最左前缀覆盖检查 |
| SPEC-DBA-OPERATIONS-05 | MUST | 新增或修改的复杂查询（多表 JOIN、分页列表、聚合统计、定时扫描）上线前 EXPLAIN 准入：禁止全表扫描与无界索引扫描，key 不得为 NULL，严控 filesort 与 temporary，扫描行数与返回行数比异常须改写 | EXPLAIN 结果存档与红线核对 |
| SPEC-DBA-OPERATIONS-06 | MUST | 大偏移分页用延迟关联或游标分页；列表与详情字段分离，分页查询禁止拉取大字段；禁止无界前导模糊匹配在百万级表执行，须时间范围收窄或前缀匹配 | 慢查询审查与 SQL 写法检查 |
| SPEC-DBA-OPERATIONS-07 | MUST | DDL 变更按表体量分级：小表低峰直接执行，中表低峰显式 INPLACE 且 LOCK=NONE，大表或改列类型先演练或用在线变更工具，禁止高峰锁全表；执行前检查长事务，DDL 会话设置锁等待超时 | DDL 分级判定与执行记录 |
| SPEC-DBA-OPERATIONS-08 | MUST | 事务短小：禁止事务内 HTTP 调用、MQ 同步发送、文件 IO；批量更新按主键排序消除循环等待；UPDATE/DELETE 命中索引并断言影响行数；状态机流转优先 CAS 条件更新 | 代码审查与死锁日志复核 |
| SPEC-DBA-OPERATIONS-09 | MUST | 备份分级：Binlog ROW 格式留存不少于 7 天支持时间点恢复；每日全量备份异机留存；重大变更前留存快照备份；每季度恢复演练验证库表完整与字符集 | 备份策略配置与演练记录 |
| SPEC-DBA-OPERATIONS-10 | MUST | 连接池按服务独立限流，总连接数不超过 MySQL max_connections 的 70%；外部数据源显式设置连接、socket、查询超时 | 连接池配置汇总核对 |

## 5. 实施步骤与推荐做法

1. 建模评审按 01-03 条核 DDL；复杂查询提交时附 EXPLAIN。
2. DDL 变更走分级判定，L2 以上记录演练或工具方案。
3. 备份策略在数据接入阶段落地并登记演练时间。
4. 连接池参数变更附总连接数核算。

## 6. 禁止事项、失败及例外

禁止 SELECT * 不受控全表更新（沿用 SPEC-DATABASE-DESIGN-05）；禁止高峰期大表直接 ALTER；禁止无备份 DELETE；禁止事务内远程调用；禁止仅存同盘备份。例外记录规则ID、理由、风险、补偿控制、期限与用户批准来源。

## 7. 实施示例与反例

正常：新查询附 EXPLAIN 显示 range 与覆盖索引；百万行表加索引低峰执行并演练耗时；备份每月异机留存并演练恢复。

反例：单列 status 建二级索引；LIMIT 100000,20 裸分页；事务内调下游 HTTP；备份只存数据库同盘。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。EXPLAIN 与 DDL 记录入 .artifacts/agent-system/dba-operations/。可判定验收：10 条规则逐条有设计文档、执行记录或评审证据；不适用项说明理由。

## 9. 版本、评审及维护

1.0.0 DRAFT · 来源 v1 DBM/DBT/DBC/DBH 条款迁移（v1 环境绑定剥离，跨引擎内容移交 SC-003）。关联总则：docs/standards/database/STANDARD.md 与 SPEC-DATABASE-DESIGN（分工：设计管建模与迁移方案，本规范管索引、锁、变更执行与备份恢复）。
