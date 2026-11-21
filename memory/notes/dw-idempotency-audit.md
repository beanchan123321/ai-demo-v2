---
topic: 数据仓幂等审查
conclusion: 幂等护栏审查必须用生产真实数据形状验证，测试形状与生产相反会自证通过；修 bug 发布必须换新 tag。
source: dw-idempotency-audit-20261105.md
last_verified: 2026-11-05
class: mixed
---

## 现状
2026-11-05 数据仓幂等专项审查：前日三修复在代码中在位，但接管护栏对 CDC 任务实际失效；P0/P1/P2/P3 已全部闭环（tag 20261105-1/-2/-3 系列）。

## 根因
- P0-1 护栏失效：startInternal 传 targetTable()（生产为 datahub.dm_xxx 逻辑名），引擎 sink tablePaths 全为 *_cdc_data 物理名 → containsTablePath 0 命中；byName 通道因唯一后缀 equals 永远 false。单测用了与生产相反的数据形状（构造 targetTable 带后缀）自证通过。
- P0-2 部署错位：修 bug 重打同一 tag，但同 tag 同引用不触发滚动 → 修复躺在镜像库没上线。
- P1：restart()/stop() 绕过 CONTROL_LOCK → 双实例并发 TRUNCATE/INSERT 翻倍。
- P2：轮询缺 jobId 路径非 CAS；markError 非条件写；Doris JDBC 无 connect/socket 超时 → CONTROL_LOCK 持有者可无限挂起；SeaTunnel 轮询 readTimeout=120s 过大（引擎挂死时 38 作业×120s=76min 空转）；delete() 无锁。
- 读取器冻结病：CDC 作业快照→binlog 切换后静默冻结——job RUNNING、checkpoint 每 60s 正常、无 ERROR，但 Source/Sink 计数零增长；规律：长快照作业（大表 ≥1.7h）切换后必冻，小表正常；疑似 binlog 客户端在提交时建立、快照期间老化死亡。
- Zeta restore 是幻觉：SeaTunnel pod 重启后 checkpoint 不存活（Hazelcast 内存态），所谓 restore 全是守卫重提的新作业 → 每次 pod 重启 = 全表 TRUNCATE 重灌（约 2~3h，大头千万行表 1.5-2h）。

## 结论
- 幂等审查法：直接拿生产引擎 running-jobs 的真实 tablePaths/jobName 形状反查代码匹配通道；测试数据形状必须与生产一致，否则自证通过。
- 发布纪律：修 bug 必须换新 tag（如 20261105-1）；同 tag + set image 不滚动是重复踩坑点；kubectl rollout status 600s 超时可能是假象（pod 实际就绪）。
- 修复模式：Doris JDBC URL 兜底 connect 10s/socket 120s + 全部 createStatement 应用 queryTimeout；轮询专用短超时客户端（read 15s/call 20s）；条件写 CAS（仅 status 匹配才标 error，如 markErrorIfStopped）；delete/stop/restart 全部纳入 CONTROL_LOCK（锁内重读+校验）。
- 冻结处置：优先重启该作业（stop/start，代价=单表重灌）而非 pod；重启 pod 前想清楚全量重灌代价；守卫判死阈值须 > pod 重启后全量重提错峰时长（MARK_ERROR_AFTER_MISSES=30×30s=15min）。
- E2E 探针法：一次性探针任务全流程验证后清理；雪花 ID 过 JSON.parse 丢精度，Long 必须字符串传输 + 响应正则提取。

## 复用条件
- 适用于一切带"自动重启守卫 + 外部作业引擎"的同步系统；Doris/SeaTunnel 版本与作业数为 26 环境快照。
