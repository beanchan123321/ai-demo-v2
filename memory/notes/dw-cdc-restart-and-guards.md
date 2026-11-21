---
topic: 数据仓 CDC 同步 · 重启护栏
conclusion: CDC 批量重启三层防双作业：活跃作业接管护栏 + 轮询 CAS + 唯一 jobName 后缀；作业健康判据看 metrics 增长而非 RUNNING。
source: dw-cdc-38-tasks-26.md
last_verified: 2026-11-05
class: mixed
---

## 现状
26 环境数据仓 38 个 CDC 同步任务曾于 2026-11-04 晚全量重启（TRUNCATE 重导）。过程暴露双作业、SeaTunnel REST 挂死、裸表视图缺失三类问题；修复随 data-warehouse 20261104-4 上线。

## 根因
1. 自动重启无幂等：轮询读到 CANCELED → 任务置 error → 退避后自动 start()，而引擎旧作业仍在跑 → 重复提交；startInternal 先 TRUNCATE 会清掉正在流式的目标表。
2. 多 pod 轮询无 CAS：轮询用旧 jobId 快照写库，覆盖其它实例刚启动的新作业状态 → 再触发自动重启双作业。
3. 引擎侧 jobName 是通用 "SeaTunnel_Job"：按名反查永远失败；Zeta 对刚终止作业有 JobMaster 清理时延，同名再提交撞窗必 500（批量 stop→submit 必现零星失败）。
4. SeaTunnel REST 挂死：Hazelcast REST 卡死（引擎日志 0 字节，log4j 不落盘只能看 pod stdout），重启 seatunnel pod 即愈（空实例无作业，安全）。
5. 裸表兼容视图缺失：物化 refresh_sql 与 BI SQL 引用旧手工作业产物的裸表名，新实例只有 *_cdc_data 物理表 → Unknown table → BI 500。

## 结论
- 三层护栏：① startInternal 在建表/清空/提交之前查引擎活跃作业（RUNNING/CREATED/SCHEDULED/STARTING/DOING_SAVEPOINT），命中即接管（updateStatus + 该 jobId）不重复提交；② 轮询写库全部 CAS（WHERE status IN ('running','syncing') AND seatunnel_job_id=期望值），affected=0 放弃并告警，启停由 CONTROL_LOCK（MySQL GET_LOCK）跨 pod 串行化；③ 提交体写 env.job.name 且带唯一后缀（-<base36 时间戳>），护栏匹配以目标表 tablePaths 为主通道（jobDag.vertexInfoMap[].tablePaths 含目标表，全局唯一）。
- restart-all-cdc 流程语义：逐任务 stopJobAndWait（旧作业至终态）→ stopped → startInternal（接管护栏→建表→补列→TRUNCATE→initial 全量快照）；批次落库，15 分钟心跳停滞自动判 INTERRUPTED。
- CDC 作业健康判据必须采样 job-info metrics 增长（两次间隔比对），绝不能只看 RUNNING 状态。
- BI 排障链：BI 500 → warehouse 日志 grep "Unknown table" → 缺哪个裸表 → 建裸表名→*_cdc_data 的 VIEW（显式列投影，不能 SELECT *，cdc 表多新列）。
- 调试事实：SM4 环境调接口需 VITE_SM4_HMAC=false（26 网关 require-sm4-mac=false，前端 sm4.js 默认 true 会加 MAC → pad block corrupted）；登录路径在 SM4 白名单跳过解密所以登录能通、写接口必炸；控制器 base path 是 /api/warehouse/sync。

## 复用条件
- 护栏模式适用于一切"轮询驱动 + 自动重启"的同步任务管理器。
- 环境锚点（2026-11-04~05 快照）：26（192.168.1.26）K8s、SeaTunnel 2.3.13、Doris datahub；同 tag 重复 ctr import + set image 同引用不触发滚动，需 kubectl rollout restart；节点 CPU requests 满仓时滚动必须 maxSurge=0/maxUnavailable=1；29→26 SSH 直传通道（1.88GB tar 18.9s）。
