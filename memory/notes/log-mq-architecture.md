---
topic: 日志链路架构（MQ 生产/消费）
conclusion: 各模块 MQ 开关位置不统一（nacos yaml / compose env / 静默降级），排查日志缺失三处都看；哈希链审计写入必须全局串行。
source: log-mq-architecture.md
last_verified: 2026-10-23
class: pattern
---

## 现状
日志推送链路：各业务模块经 RocketMQ 投递操作/异常/审计日志，admin-log 消费落库。

## 根因（排查要点）
各模块 MQ 生产者开关位置不统一，排查"某模块日志没进库"时三处都要看：
1. nacos yaml 有无 rocketmq.name-server（多数服务用此模式，@ConditionalOnProperty(name-server)）。
2. compose/部署环境变量 ROCKETMQ_ENABLED=true（个别服务专用，只查 nacos 会误判）。
3. common 的 OperationLogAspect 用 @Autowired(required=false) RocketMQTemplate，模板缺失时静默跳过（debug 级日志）→ 配置断了无感知。

## 结论
- admin-log 消费 3 主题：user-operation-log / operation-exception-log / access-audit-log，各配 DLQ；网关 GlobalLogFilter 每请求投递 access-audit-log（OPTIONS 与 /actuator 跳过）。
- 审计哈希链写入必须全局串行（synchronized + TransactionTemplate 包事务，锁在提交后才释放）：并发 selectLastHash 会取到同一 prevHash 导致 verifyChain 报链断裂。
- 日志保留策略：按 log.retention-days（默认 90，<=0 禁用）每日分批删流水表；审计哈希链表不参与清理。

## 复用条件
- 纯模式知识，v2 日志/审计链路设计直接适用；具体模块清单随版本演进，以当前代码为准。
