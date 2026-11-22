---
task: dw-bi-migration
status: APPROVED
version: 1.0.0
date: 2026-11-22
owner: data_engineer
---

# SeaTunnel CDC 同步链路工程模式（dw-bi-migration）

本文固化 V1 实测验证的 SeaTunnel 2.3.x CDC（connector-cdc-mysql，MySQL → Doris）工程模式，供 v2 沿用实现（Bean 2026-11-22 指令 Doris/SeaTunnel 技术沿用）。环境值（实例数、IP、任务清单）以运行环境登记为准，不写入本文。

## 1. 链路形态

1. 作业由 data-warehouse 服务提交：dw_sync_task 登记（源数据源/源表/目标表/模式/水位），dw_seatunnel_job 记录引擎作业执行。
2. Doris sink 目标表命名 `{target}_cdc_data`，UNIQUE KEY(源表主键) 模型 + merge-on-write；主键列强制前置，无主键源表阻断（upsert 依赖主键）。
3. `sink.enable-delete=true` 实现 DELETE 随 binlog 同步；batch 模式建 DUPLICATE KEY(首列) 模型。
4. JDBC 轮询版同步为死代码，禁止在其上迭代。

## 2. 2PC 关闭与 label 幂等

1. `sink.enable-2pc=false`：FE→BE 307 重定向致 pre-commit 偶发失败，2PC 不开；关闭后 at-least-once 语义依赖 UNIQUE KEY 主键幂等去重，不产生重复行。
2. label 幂等：每次提交携带唯一 label，重试由引擎按 label 去重；全量快照重放作为兜底。
3. checkpoint.interval 60s / timeout 600s。

## 3. server-id 防撞

1. CDC 副本 server-id 由 taskId 稳定派生：`2 + (taskId mod 9e8)`。
2. 提交前查询源库 `SHOW REPLICAS` 与 `@@server_id` 占用集合，冲突顺延，禁止固定值。

## 4. 三层重启护栏（防双作业）

| 层 | 机制 | 要点 |
|---|---|---|
| ① 活跃作业接管 | startInternal 在建表/清空/提交之前查引擎活跃作业（RUNNING/CREATED/SCHEDULED/STARTING/DOING_SAVEPOINT） | 命中即接管（更新状态 + jobId），不重复提交；护栏匹配以目标表 tablePaths 为主通道（jobDag.vertexInfoMap[].tablePaths 全局唯一），禁止按 jobName 反查（jobName 带唯一后缀，equals 永假）；测试数据形状必须与引擎真实 tablePaths 形状一致，否则自证通过 |
| ② 轮询 CAS | 轮询写库全部条件更新：`WHERE status IN ('running','syncing') AND seatunnel_job_id = 期望值` | affected=0 放弃并告警，防多 pod 旧 jobId 快照覆盖新作业状态；状态语义：404/空体=作业不存在，网络/解析失败=未知抛异常，连续 miss 达阈值才标 error，miss 计数 remove 放在确认非空之后 |
| ③ CONTROL_LOCK | start/stop/restart/delete 全部纳入 MySQL GET_LOCK 串行化 | 锁内重读 + 校验；JDBC 连接配 connect/socket 超时与 queryTimeout，防锁持有者无限挂起 |

提交体写 `env.job.name` 且带唯一后缀（base36 时间戳），供引擎侧排查与护栏兜底；批量 stop→submit 存在 Zeta JobMaster 清理时延撞窗，同名再提交会 500，唯一后缀规避。

## 5. TRUNCATE 重灌语义

1. 每次启动 startInternal 执行 TRUNCATE + initial 全量快照：换取清幽灵行的确定性，代价是重灌 IO；重 IO 窗口评估错峰并获用户确认（SPEC-DATA-WAREHOUSE-08）。
2. restart-all-cdc 逐任务 stopJobAndWait（旧作业至终态）→ stopped → startInternal；全量执行会触发重灌风暴，须评估错峰时长。
3. SeaTunnel pod 重启 = 全量重灌：Zeta checkpoint 为 Hazelcast 内存态不存活，所谓 restore 均为守卫重提的新作业；重启 pod 前先算全量重灌代价（大表为主耗时项）。
4. 批次进度落库 dw_sync_restart_batch（多实例共享），update_time 为心跳，停更超阈值（如 15 分钟）惰性标 INTERRUPTED 自愈。

## 6. 冻结病与重启代价

1. 冻结病：CDC 作业快照 → binlog 切换后静默冻结——job RUNNING、checkpoint 正常、无 ERROR，但 Source/Sink 计数零增长；长快照作业切换后必冻，小表正常（疑似 binlog 客户端快照期间老化死亡）。
2. 处置优先级：重启该作业（代价 = 单表重灌）优先于重启 pod（代价 = 全表重灌）；冻结作业由守卫按 metrics 停滞判死后自动退避重启。
3. 守卫判死阈值必须大于 pod 重启后全量重提错峰时长，避免误判连环重启。

## 7. 健康判据：看 metrics 增长

1. 作业健康判据 = 两次间隔采样 job-info metrics（read/write row count）比对增长，绝不能只看 RUNNING 状态。
2. REST 入口 5801：`GET /hazelcast/rest/maps/job-info/{id}`，errorMsg 看真因；2.3.x 并跑 REST v2（8080）不被服务端使用，勿改端口。
3. REST「不可达」先排除 pod churn（CPU 饥饿下 JVM 启动慢、readiness 抖动、Terminating pod 路由失效），再判引擎故障；重启 seatunnel pod（空实例无作业）安全。

## 8. 调度与锁入口

1. 定时任务全部走自管理守护线程池 + MySQL advisory lock（POLL_LOCK / REFRESH_LOCK / BATCH_TRIGGER_LOCK / CONTROL_LOCK），禁止回迁 @Scheduled（共享调度器多实例静默停摆）。
2. 调度线程池 `spring.task.scheduling.pool.size: 4` 起，防大表刷新饿死状态轮询。
3. JVM 必须带 `-Duser.timezone=Asia/Shanghai`，否则守卫退避比较错位时区永不拉起。
4. SeaTunnel 配置无 @RefreshScope，改 Nacos 后需重启验证；seatunnel.yaml 为 bind mount，docker restart 不加载新挂载文件。

## 9. schema 演进

1. 源表加列自动 ADD COLUMN（新列在 SELECT 末尾），安全加宽（varchar 变长/整数宽化/float→double/decimal 提精度）自动 MODIFY；缩窄/跨类型告警人工处理；Doris Key 列只告警不改；源表删列自动 DROP 非 Key 列。
2. 变更后 waitForColumnsVisible 轮询生效再提交作业。
3. Doris MySQL 协议元数据字符列 precision 恒为 85，SELECT 侧 varchar 长度不可自动检测，dorisType 归 STRING 是唯一安全做法。

## 10. 重跑幂等与停用断环

1. CDC 链路幂等 = UNIQUE KEY 主键 upsert（重灌不翻倍）；物化链路幂等 = INSERT...SELECT 整表重灌（同输入行数一致，SPEC-DATA-WAREHOUSE-06）。
2. 同步链路停用按断环顺序：停调度入口 → 停作业（至终态）→ 停守卫 → 核验零复活，操作记录留存。
3. 同表双作业禁止（SPEC-DATA-WAREHOUSE-07）；作业启停只走带锁入口。

