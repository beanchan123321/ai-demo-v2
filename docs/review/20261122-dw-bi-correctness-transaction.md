# 20261122 dw-bi 正确性与事务审查报告（子审 B）

- 审查对象：api/data-warehouse（150 main java）事务链；api/data-bi 由子审覆盖公开链路与事务面
- 规范依据：docs/standards/backend/transactions.md SPEC-TRANSACTIONS-01~08（v1.0.0 APPROVED，先读后审）
- 执行者：sub_dw_tx（事务链专项子代理）+ 主审独立复核（P0/P1 证据逐条抽查通过）
- 原始证据：.artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-dw-bi/dw-tx/（findings.md 155 行 / evidence.md 22 节）
- 日期：2026-11-22 ~ 11-23 · 未改任何业务代码

## 统计

| 严重度 | 数量 | 说明 |
|---|---|---|
| P0 | 1 | 立即数据损坏风险 |
| P1 | 4 | 生产事故风险 |
| P2 | 8 | 条件触发债务 |
| P3 | 4 | 建议/澄清 |

全部为 data-warehouse；分类：新增 9、既有债务 5、误报澄清 3。

## P0

### F-01 物化刷新 DROP→CREATE→INSERT 全程无事务、无补偿（SPEC-05/07/08）
- ApiSourceRefreshScheduler.java:200-231（materializeTable）
- 主审复核：属实。DROP TABLE IF EXISTS → CREATE → 批量 INSERT（209-231 行）单连接执行，任一步失败（API 超时/FE 抖动/类型规整抛错/BE 磁盘满）物化表停在不存在或空表状态，引用它的全部数据集与图表读错。失败仅记 tableResults 日志，无告警落库、无对账任务。
- 触发条件：API 刷新调度（每分钟）中任一外部步骤失败。
- 分类：新增（无豁免声明）。

## P1

### F-02 TRUNCATE 后 INSERT SELECT 失败无重灌（SPEC-05/08）
- MaterializedTableRefreshService.java:143-167；主审复核属实（153-164 行 TRUNCATE→INSERT→waitForDataVisible，catch 仅 results.put("ERROR:...")）。
- 失败窗口最长 5 分钟（下次调度），期间依赖表读空；无 doris_sync 标记、无告警落库。

### F-03 DatasetServiceImpl create/update 事务内执行外部 Provider 调用（SPEC-04）
- DatasetServiceImpl.java:230-267、275-319、891-918（extractSqlFields 对源库真实执行 sql+LIMIT 0）。
- 源库慢查询直接放大本地事务持锁窗口。

### F-04 DatasourceServiceImpl create/update/validateById 事务内连接测试 + 隧道/池销毁（SPEC-04/05）
- DatasourceServiceImpl.java:92-129、146-179、299-331、359-374。
- update/delete 中 sshTunnelManager.closeByKey 与连接池销毁是外部副作用：后续 DB 写失败回滚后资源已销毁不可恢复，产生半状态。

### F-05 Excel 导入分批 Stream Load 中途失败：残数据不可恢复、重试被名称唯一性卡死（SPEC-05/06/08）
- ExcelImportService.java:170-193（写入失败分支）、141-144（名称唯一性）、159-168（建表失败路径闭环良好）。
- 主审复核属实：注释宣称"标记未同步+对账日志"闭环，实际 Doris 残留部分批次行，不删除、不重试、无对账任务；用户重试导入被"数据集名称已存在"拒绝，必须人工清理。

## P2（摘要）

| 编号 | 位置 | 要点 |
|---|---|---|
| F-06 | DatasetServiceImpl.java:777-797 | extractFields catch(Exception) 吞失败照常提交（注释已声明取舍，需 ADR 豁免或失败标记），SPEC-03 |
| F-07 | SyncTaskServiceImpl.java:217-236 | update→sleep(3000)→restart 在 HTTP 线程，最长挂起约 1 分钟（stopJobAndWait 60s），无事务是正确选择 |
| F-08 | SyncTaskServiceImpl.java:218-224 | update 自动重启与 start/stop 锁口径不一致（最终仍拿 CONTROL_LOCK，安全） |
| F-09 | BatchSyncScheduler.java:39-40,92-106 | 内存锚点丢失触发计划外全量重灌（IO 高峰，无双写） |
| F-10 | DatasetController.java:189-216 | 导出分页循环每页完整查询含 COUNT，最多约 2097 次，N+1 型放大 |
| F-11 | MaterializedTableRefreshService.java:286-322,349-356 | @Transactional 内嵌 Doris 探测 + 循环单删，SPEC-04 |
| F-12 | DatasetServiceImpl.java:1396-1478 | saveCalcField/copyField 无事务边界（单写语句，低风险，风格不一致） |
| F-13 | CdcClusterLock.java:32-47 + SyncTaskServiceImpl 持锁点 | GET_LOCK 会话级锁被服务端主动回收（wait_timeout/DBA kill）即释放，另一实例抢锁与原实例已提交的 TRUNCATE/SeaTunnel 作业交错 → 双实例脑裂；类注释只覆盖"无租约过期误放锁"半边场景 |

## P3

- F-14 DatasetFieldSyncService.java:116-131 循环单条 updateById（REQUIRES_NEW 内 N 次 UPDATE）。
- F-15 DataIntelligenceServiceImpl.java:75-86 saveFieldMetas 先删后插无唯一约束兜底（并发双击可重复/冲突）。
- F-16 SyncTaskServiceImpl.java:109-119 分页参数未钳制（负 offset）。
- F-17 AiConfigGenerationServiceImpl.java:136-160 sleep 上下文澄清（无事务无锁，合规）。

## 误报澄清（任务点名项全部核销）

1. REQUIRES_NEW 自调用失效不成立：DatasetFieldSyncService 两处 REQUIRES_NEW（:43/:110）均经注入 bean 代理调用（AiConfigGenerationServiceImpl.java:113/370），MaterializedTableRefreshService.synchronizeDatasetFields 由 Controller 直调。代理路径全部成立，SPEC-02 合规。
2. Thread.sleep 持锁明细：不持锁仅 SyncTaskServiceImpl:222 与 AiConfigGenerationServiceImpl:152；持锁内最长路径为批次错峰 30s×38≈19 分钟（:1082）。无死锁风险。全量表见 evidence.md 证据 22。
3. mapper XML 注入面：DwSyncTaskMapper.xml:125-164 CAS 语句全部 #{} 绑定，无 \${} 用户输入路径。

## 合规亮点

- CAS affected=0 处理齐备（casWrite/markErrorForGuard，多 pod 防覆盖）。
- SeaTunnel 提交幂等护栏（findActiveJobIdByTask + label 幂等）。
- 四把集群锁分工明确（BATCH_TRIGGER_LOCK/POLL_LOCK/REFRESH_LOCK/RESTART_BATCH_SUBMIT_LOCK）。
- ExcelImportService 建表失败路径 cleanupMetadata 反向清理闭环设计良好（缺口仅在中途写入失败分支）。

## SPEC 逐条映射

| 规则 | 结论 |
|---|---|
| SPEC-01 | DatasetService 写路径基本符合；saveCalcField/copyField 无事务（F-12） |
| SPEC-02 | 代理路径全部成立（澄清 1） |
| SPEC-03 | rollbackFor 全覆盖；extractFields 吞异常为声明取舍（F-06） |
| SPEC-04 | F-03/F-04/F-11 违反（事务内外部调用） |
| SPEC-05 | F-01/F-02/F-05 外部副作用失败无补偿；数据面执行（Milvus/ES 未接入）不涉及 |
| SPEC-06 | SeaTunnel 幂等合规；Excel 重试被卡死（F-05）；saveFieldMetas 无兜底（F-15） |
| SPEC-07 | F-13 脑裂窗口；其余锁策略齐备 |
| SPEC-08 | F-01/F-02/F-05 失败链不可追踪/不可恢复 |
