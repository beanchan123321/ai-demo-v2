---
topic: 数据同步
conclusion: CDC 管道的关键稳定性全在调度与锁：线程池/分布式锁/server-id 防撞/时区，配置改动必须重启验证
source: data-sync-architecture.md
last_verified: 2026-10-22
class: mixed
---

# SeaTunnel CDC 同步链路关键坑（MySQL→Doris）

## 现状

v1 数据同步走 SeaTunnel 2.3.13 binlog CDC（connector-cdc-mysql），作业由 data-warehouse `SyncTaskServiceImpl` 提交，Doris sink 写 `{target}_cdc_data`（UNIQUE KEY 模型）。JDBC 轮询版 `CdcSyncService` 是无调用方死代码，勿在其上迭代。

## 根因

多实例部署下 @Scheduled 共享调度器会静默停摆（无异常日志、线程空闲）；单实例内存态（miss 计数、批次进度）在重启/多 pod 下失效；SeaTunnel 作业状态查询把"网络失败"和"作业不存在"混为一谈导致误判。

## 结论（按主题）

- **调度与锁**：定时任务全部改自管理守护线程池 + MySQL advisory lock 互斥（POLL_LOCK/REFRESH_LOCK/BATCH_TRIGGER_LOCK），勿回迁 @Scheduled；调度线程池 `spring.task.scheduling.pool.size: 4`（默认单线程会被 10-20 分钟的大表刷新饿死状态轮询）。
- **作业状态语义**：404/空体=不存在（null），网络/解析失败=未知（抛异常）；连续 miss 计数达阈值才标 error；miss 计数 remove 必须放在确认状态非空之后。
- **配置陷阱**：SeaTunnelConfig 无 @RefreshScope，改 Nacos 后需重启；seatunnel.yaml 是 bind mount，docker restart 不加载新挂载文件，需 docker cp 或 recreate；data-warehouse JVM 必须带 `-Duser.timezone=Asia/Shanghai`（否则守卫退避比较错位 8 小时永不拉起）。
- **schema 演进**：加列自动 ADD COLUMN；安全加宽（varchar 变长/整数宽化/float→double/decimal 提精度）自动 MODIFY，缩窄/跨类型告警人工；Doris Key 列只告警不改；源表删列自动 DROP 非 Key 列；变更后 waitForColumnsVisible 轮询生效再提交作业。Doris MySQL 协议元数据的字符列 precision 恒为 85——SELECT 侧 varchar 长度不可自动检测，dorisType 归 STRING 是唯一安全做法。
- **首次建表**：CDC 建 UNIQUE KEY(源表主键) 模型（主键列强制前置；无主键阻断——upsert 依赖主键）；batch 建 DUPLICATE KEY(首列)。
- **server-id 防撞**：CDC 副本 server-id 由 taskId 稳定派生（`2 + taskId mod 9e8`），提交前查 SHOW REPLICAS + @@server_id 占用集合冲突顺延。
- **可靠性**：`sink.enable-2pc=false`（FE→BE 307 重定向致 pre-commit 偶发失败）+ label 幂等 + 全量快照重放兜底；checkpoint.interval 60s/timeout 600s；sink.enable-delete=true + UNIQUE KEY merge-on-write 实现 DELETE 秒级同步；关 2PC 后 at-least-once 按主键幂等无重复行；每次启动 TRUNCATE + initial 全量重灌（清幽灵行的取舍，"重启全部 CDC"会触发重灌风暴）。
- **守卫自愈**：error 任务退避 3 分钟自动重启（内存计数上限 10 次，锁内执行）；批次进度迁 DB 表（心跳停更 15 分钟惰性标 INTERRUPTED 自愈）。
- **Doris BE 内存是刷新卡死头号根因**：容器 8G + mem_limit 6144M + workload group 30%；卡写入看 be.INFO 的 "memtable memory hard limit"。
- **诊断利器**：`curl http://127.0.0.1:5801/hazelcast/rest/maps/job-info/{id}` 看 errorMsg 真因；`docker exec <c> kill -QUIT 1` 打线程 dump。
- **容器 jar 更新**：Dockerfile FROM 固定 tag + COPY jar 重建镜像后 compose up -d；**禁止只 docker cp 进容器**——下次 recreate 回滚到旧 jar（曾致"部署丢失"反复排查）。
- **选数据源要精确匹配 database 字段**（"sys_user"是"sys_user_log"子串，曾误配导致自动建表静默跳过）。

## 复用条件

- SeaTunnel/Doris/多实例部署的任何数据管道；调度器守护线程 + advisory lock 模式通用于多副本定时任务。v1 特定：38 个 CDC 任务、compose 挂载路径（最后验证 2026-10-22）。
