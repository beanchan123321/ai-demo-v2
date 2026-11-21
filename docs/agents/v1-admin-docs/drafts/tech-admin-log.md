# admin-log 技术开发文档

> 版本：v1.0 · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先；已通过独立验收（PASS WITH NOTES，2026-11-21）。
> 事实源：docs/agents/v1-admin-docs/inventory/admin-log.md（盘点 2026-11-21）+ 仓库代码复核（三个 Controller / LogTopics / application.yaml 现读）。

## 1. 模块概述

admin-log 是日志收集与审计服务（spring.application.name=admin-log，启动类 com.aidemo.api.log.UserLogApplication）：RocketMQ 消费方（操作日志/异常日志/访问审计/死信管理）+ 日志查询 API 提供方。本服务自身不直接采日志：写入链路为「生产端异步发 RocketMQ → admin-log 消费者批量落库」，三类日志均无 HTTP 写入接口；查询接口直接读库。启用 @EnableScheduling（清理与哈希链巡检定时任务）。

| 项 | 值 | 说明 |
| --- | --- | --- |
| 启动类 | com.aidemo.api.log.UserLogApplication | 扫描 com.aidemo.api.log + com.aidemo.common，Nacos 注册发现 + @EnableScheduling |
| 端口 | 8085 | application.yaml 兜底值，Nacos admin-log.yaml 优先级更高可覆盖 |
| 上下文路径 | 无 server.servlet.context-path | 接口前缀 /api/log，经网关路由 Path=/api/log/** → lb://admin-log |
| 数据库 | MySQL 专用日志库 sys_user_log | 连接串 jdbc:mysql://localhost:3306/sys_user_log（兜底），账号默认 ai_user_log；原生 MyBatis（非 Plus），XML 手写 SQL |
| 依赖中间件 | MySQL、RocketMQ、Redis、Nacos | RocketMQ name-server 兜底 localhost:9876（生产者 group admin-log-producer-group：死信重放 + DLQ 告警用）；Redis 用于审计哈希链写锁（AuditChainLock）、死信去重 SETNX、权限快照校验、ClusterJobLock 定时任务互斥 |
| 技术栈要点 | Spring Boot 4 + Spring Cloud Alibaba + rocketmq-spring-boot-starter 2.3.2 + EasyExcel | 雪花 ID worker-id 经 SNOWFLAKE_WORKER_ID 环境变量按实例分配；Testcontainers 集成测试 |
| 可观测 | Actuator + Micrometer Prometheus（/actuator/prometheus）、Zipkin/Brave | — |
| 代码规模 | 主代码约 40 个 Java 文件 + 测试 12 个文件 | controller 3 / consumer 7 / service 5+5 / task 2 / support 4 / entity 8 / mapper 5 / vo 6 / config 2 |
| v1 → v2 | 源文件（Java/XML/YAML/SQL/测试）git diff 零差异 | pom 仅坐标变化（ai.demo:1.0-SNAPSHOT）；v1 target/ 与 logs/ 构建产物未迁移 |
## 2. 架构与依赖（与其他服务协作方式）

### 2.1 生产端（admin-log 之外）

| 生产方 | 位置 | 主题 | 触发条件 |
| --- | --- | --- | --- |
| 操作日志 + 异常日志 | common/aspect/OperationLogAspect（AOP 切面，方法级/类级 @OperationLog；@ConditionalOnClass(Servlet)，WebFlux 网关自动跳过） | user-operation-log（操作）/ operation-exception-log（异常） | 方法执行后异步 asyncSend；失败路径 status=0 操作日志 + 非 BusinessException 才发异常日志；RocketMQTemplate 缺失（@Autowired(required=false)）时 debug 日志静默跳过 |
| 未捕获异常兜底 | common/handler/GlobalExceptionHandler | operation-exception-log | 切面未发异常日志时补发（EXCEPTION_LOGGED attr 防重）；BusinessException 与 404 不进异常管道 |
| 访问审计日志 | gateway/admin-gateway/filter/GlobalLogFilter（order = HIGHEST_PRECEDENCE+4，位于鉴权后） | access-audit-log | 每个请求终态（doFinally 含 error 信号）异步投递；OPTIONS 与 /actuator（精确及子路径）跳过；查询串脱敏（token/password/pwd/passcode/secret/authorization 等 → ***） |
| 访问审计重试补偿 | gateway/filter/AuditLogSender | access-audit-log | MQ 发送失败入有界内存队列（10000）重试（5s 间隔，单条 ≤5 次，单轮 ≤500），超限丢弃并 60s 节流告警 |

生产端共性：消息体含 messageId=UUID（消费端幂等键）、requestId（网关 X-Request-Id，审计串链）；操作日志参数递归脱敏（password/secret/token/credential/apikey → ******，phone/email/idcard/bankcard → 部分打码）+ CRLF 清洗。

### 2.2 与网关/其他服务的关系

| 关系 | 说明 |
| --- | --- |
| 网关 | /api/log/** 经 admin-gateway 鉴权链（JWT + 权限快照校验）后路由到本服务；X-Operator-Id / X-Operator-Name / X-User-Id / X-Username 为网关注入的可信头（带 HMAC 签名），服务不重复校验 JWT；操作人取网关注入头 |
| admin-api / admin-auth | 操作日志生产方（@OperationLog 切面）；鉴权失败审计生产方（/check 401/403 → access-audit-log）；权限快照 auth:permissions:{userId} 供死信重放二次校验读取 |
| monitor-alert-event | DLQ 告警经 DlqAlertSender 投 monitor-alert-event 生成站内 HIGH 告警（source=admin-log, alertType=DLQ_DEAD_LETTER）；该主题的消费与展示在告警侧 |
| 数据字典 | docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121）只覆盖 admin 平台库 17 表，日志库 sys_user_log 表未登记（字典尾注自我声明「待接入后补登」） |
## 3. 接口清单（全部 10 个端点）

统一响应包装 Result / PageResult（common 模块）。权限说明：「网关鉴权」指请求须经 admin-gateway 鉴权链（JWT + 权限快照校验），服务不重复校验 JWT。

### 3.1 LogController（/api/log，7 个端点）

| HTTP 方法 | 完整路径 | 功能 | 权限 | 备注 |
| --- | --- | --- | --- | --- |
| GET | /api/log/operation/page | 分页查询操作日志 | 网关鉴权（服务内无注解校验，api_path 授权在网关侧） | 筛选：module/operatorName/status/startTime/endTime/keyword |
| POST | /api/log/operation/detail | 操作日志详情（含 request_params/error_msg 大字段） | 网关鉴权 | 请求体 {"id": ...}（IdSo）；URL 去 ID 契约：原 GET /operation/{id} 翻转 |
| GET | /api/log/operation/export | 导出操作日志 Excel（EasyExcel 流式写 response） | 网关鉴权 + @OperationLog(module=日志管理, operation=导出操作日志) 审计 | 单次上限 10000 条，keyset 分批（每批 500），公式注入中和，文件名 操作日志_yyyyMMddHHmmss.xlsx |
| GET | /api/log/exception/page | 分页查询异常日志 | 网关鉴权 | 筛选：module/operatorName/exceptionType/startTime/endTime/keyword |
| POST | /api/log/exception/detail | 异常日志详情（含 stack_trace） | 网关鉴权 | 请求体 {"id": ...} |
| GET | /api/log/access/page | 分页查询访问审计日志 | 网关鉴权 | 筛选：username/accessUri/keyword/startTime/endTime |
| POST | /api/log/access/detail | 访问审计详情（预留，前端暂无详情弹窗） | 网关鉴权 | 请求体 {"id": ...} |

注意：page / detail 查询接口有意不加 @OperationLog（避免「查日志产生日志」自反馈放大哈希链争抢，SEC-021/SEC-006 整改口径）；export 例外，保留审计注解。

### 3.2 DeadLetterController（/api/log/dead-letter，1 个端点）

| HTTP 方法 | 完整路径 | 功能 | 权限 | 备注 |
| --- | --- | --- | --- | --- |
| POST | /api/log/dead-letter/replay | 死信重放：把 log_dead_letter 待重放记录重投回原业务主题，补录丢失的日志流水 | 双层：① 网关 api_path 放行；② 服务内 DeadLetterReplayPermissionGuard 二次校验（权限编码 log:deadletter:replay，配置项 aidemo.audit.deadletter-replay-perm；或运维白名单 aidemo.audit.deadletter-operators，默认 admin；fail-closed 403） | 请求体可省略（= 全部待重放）；支持 consumerGroup/startTime/limit（默认 500，上限 1000）；@OperationLog(module=日志管理, operation=死信重放)；操作人取网关注入头 |

Guard 校验顺序：先用户名白名单（不依赖 Redis），再 Redis 权限快照 auth:permissions:{userId}.permCodes；快照缺失 / Redis 异常一律拒绝。权限种子：mysql/migration/20261115-admin-log-dlq-perm.sql。

### 3.3 AuditLogController（/api/log/audit-logs，2 个端点）

| HTTP 方法 | 完整路径 | 功能 | 权限 | 备注 |
| --- | --- | --- | --- | --- |
| GET | /api/log/audit-logs | 分页查询审计日志（哈希链表） | 网关鉴权 | 参数 username/action/pageNum/pageSize；本地钳制 pageNum≥1、pageSize 1–200 |
| GET | /api/log/audit-logs/verify | 校验审计日志哈希链完整性（等保 2.0 三级安全审计） | 网关鉴权 | 校验失败返回 code=500 + 断链定位信息；每日巡检由 AuditChainVerifyTask 承担，本端点供手工触发 |
## 4. 核心机制与流程

### 4.1 三主消费者（RocketMQListener<String>，批拉取 consumeMessageBatchMaxSize=50，maxReconsumeTimes=3）

| 消费者 | Topic | Group | 行为 |
| --- | --- | --- | --- |
| UserOperationLogConsumer | user-operation-log | user-operation-log-group | 解析 → 批内 messageId 去重 → 实体截断（TruncateUtil 按列宽）→ saveBatch 单事务多行插入（INSERT ... ON DUPLICATE KEY UPDATE id=id 幂等，0 行=整批重复按成功处理）；安全关键模块（用户/角色/角色组/权限/菜单/部门管理，含 login/logout）的非查询操作同步写等保审计哈希链（AuditLogService.saveBatch）；审计链写失败时原始消息体逐条落死信表（可经重放接口补录） |
| OperationExceptionLogConsumer | operation-exception-log | operation-exception-log-group | 同上幂等落库，无审计链联动 |
| AccessAuditLogConsumer | access-audit-log | access-audit-log-group | 同上幂等落库；access_uri 列宽 500 |

三个 DLQ 消费者（topic %DLQ%{业务组}，group {业务组}-dlq-group，maxReconsumeTimes=3）：死信体落 log_dead_letter（recordOrThrow 失败抛出触发 RECONSUME_LATER）+ 经 DlqAlertSender 投 monitor-alert-event 生成站内 HIGH 告警。

消息格式兼容：String 监听 + splitMessages() 双格式分流（[ 开头按 JSON 数组逐元素，{ 开头包装单元素批），兼容 common 切面的单对象发送与批量发送方；poison message（反序列化失败）不阻塞整批，直接落死信表。

消费失败路径：落库异常抛 BusinessException → RocketMQ 重试 3 次 → %DLQ%{group} → DLQ 消费者落库 + 告警。

### 4.2 messageId 幂等

- 生产端每条消息带 messageId=UUID；消费端批内去重 + 落库层 INSERT ... ON DUPLICATE KEY UPDATE id=id（user_operation_log / operation_exception_log / access_audit_log 均有 uk_message_id 唯一键），0 行更新=整批重复按成功处理，对齐 RocketMQ at-least-once 语义。

### 4.3 等保哈希链（Redis 锁 + FOR UPDATE 三重互斥）

AuditLogServiceImpl.saveBatch 三重保护：

| 层 | 机制 | 要点 |
| --- | --- | --- |
| ① JVM | synchronized | 单实例互斥 |
| ② 跨进程 | AuditChainLock（Redis SETNX 命名锁，租约 120s；竞争 50×200ms≈10s 有界重试） | fail-closed：Redis 异常抛出中止本轮写入，交 MQ 重试 |
| ③ 数据库 | 事务内 selectLastHash ... FOR UPDATE 链尾行锁 | 空表锁不到行，first-insert 由 Redis 锁兜底；TransactionTemplate 保证锁包住整个事务（提交后释放） |

哈希输入 = id+userId+username+action+resource+ipAddress+userAgent+requestBody+responseCode+timestamp(截断秒)+prevHash，SHA-256；2026-11-15 起新行用 v2 长度前缀格式（len:segment|），存量 v1 行不重算不迁移，verify 双格式兼容复核。

### 4.4 DLQ 与死信重放（DeadLetterLogServiceImpl.replayPending）

| 环节 | 事实 |
| --- | --- |
| 死信落库 | 三个 %DLQ% 消费者落 log_dead_letter；去重：messageId 或 topic/group/body SHA-256 摘要 → Redis admin-log:dlq:dedup:* SETNX（TTL 7 天；Redis 异常 fail-open 放行落库） |
| 待重放条件 | replay_time IS NULL 且非 poison（fail_reason 不以「JSON反序列化失败 / 批量JSON解析失败」开头） |
| 重投 | 按消费组→原主题白名单（3 组固定映射）syncSend 重投回原业务主题 |
| 回填 | 成功回填 replay_time/replay_result（仅待重放态可标记，防并发重复）；发送失败条数计入 result.failed 可再次重放 |
| 告警 | DLQ 落库同时投 monitor-alert-event 站内 HIGH 告警 |

### 4.5 保留 200 天清理策略（LogRetentionTask）

| 项 | 事实 |
| --- | --- |
| 调度 | @Scheduled(cron=${log.retention-cron:0 30 3 * * ?}) 每日 03:30 |
| 保留期 | log.retention-days（代码默认 200 天，等保 >6 个月法定留存；≤0 禁用） |
| 范围 | 仅 user_operation_log / access_audit_log / operation_exception_log 三张流水表；admin_audit_log（等保哈希链）与 log_dead_letter 不参与清理 |
| 分批 | 每批 2000，单表单次上限 50 万，剩余次日继续 |
| 集群互斥 | ClusterJobLock.runOnce（Redis 主 + 数据库 sys_scheduler_job_slot 唯一索引兜底）保证单节点执行 |
| 哈希链巡检 | AuditChainVerifyTask：@Scheduled(cron=${aidemo.audit.verify-cron:0 10 3 * * ?}) 每日 03:10（错开清理窗口）；开关 aidemo.audit.verify-enabled 默认开；分段流式校验（每段 500 条，按 id 升序）；断链/篡改时 ERROR 日志含 failedAt 定位供告警采集；异常全捕获保证槽位必达 DONE |
| 应用日志 | logback：控制台 + 全量滚动文件（按天 + 100MB，保留 190 天，总量 10GB）+ ERROR 独立文件（同步队列 8192，neverBlock=false 审计证据不丢）；LOG_DIR 环境变量控制输出目录；无归档到冷存储/数仓机制（归档仅依赖保留期删除） |
### 4.6 查询能力

| 能力维度 | 操作日志 | 异常日志 | 访问审计 | 审计哈希链 |
| --- | --- | --- | --- | --- |
| 分页 | pageNum≤2000 钳制 + pageSize 钳制（BasePageQuery） | 同左 | 同左 | 本地钳制 pageNum≥1、pageSize 1–200 |
| 筛选条件 | module(精确)、operatorName(模糊)、status(精确)、startTime/endTime、keyword(模糊: operation/description/request_uri) | module(精确)、operatorName(模糊)、exceptionType(模糊)、startTime/endTime、keyword(模糊: operation/description/request_uri/exception_type) | username(模糊)、accessUri(模糊)、startTime/endTime、keyword(模糊: access_uri/username/ip/required_perm/service_name) | username(模糊)、action(精确) |
| 排序 | create_time DESC, id DESC | 同左 | 同左 | id DESC |
| 大字段策略 | 列表不含 request_params/error_msg（deferred join 分页 + 详情按 id 取全列） | 列表不含 request_params/exception_message/stack_trace | 列表不含 query_string/error_message | 全列返回（SELECT *，无 deferred join） |
| COUNT | 准确 COUNT（不封顶；服务层注释提及上限但当前 XML/实现未封顶） | 同左 | 同左 | 准确 COUNT |
| LIKE 转义 | operatorName/keyword 预转义 %/_/\（COD-SQL-04，XML ESCAPE '\\'） | operatorName/exceptionType/keyword 同左 | username/accessUri/keyword 同左 | username 同左 |
| 导出 | EasyExcel 流式写 response（xlsx，单次 ≤10000 条，keyset 分批 500，不含 TEXT 大字段，公式注入中和，列=模块/操作/描述/请求方法/请求URI/操作人/耗时/状态/IP/时间） | 无导出 | 无导出 | 无导出 |

补充：keyword 均不进 TEXT/LONGTEXT 大字段列（防大字段 LIKE 全扫）。

### 4.7 sys_user_log 库 5 张表（DDL 事实源 ops/mysql/init/03-log-schema.sql）

数据库名 sys_user_log（独立日志库，admin 平台库 17 表之外的独立 schema）。

| 表 | 列数 | 关键列与索引 |
| --- | --- | --- |
| user_operation_log（用户操作日志） | 16 | id(PK,雪花)、message_id(UK,varchar40)、module(50)、operation(50)、description(255)、http_method(10)、request_uri(255)、request_params(text)、execution_time(bigint)、status(tinyint, 0失败/1成功)、error_msg(text)、operator_id(bigint)、operator_name(50)、ip(50)、request_id(64)、create_time(datetime)；索引：uk_message_id、idx_module、idx_create_time_id、idx_operator_name、idx_module_create_time、idx_status_create_time_id、idx_module_create_time_id、idx_request_id |
| operation_exception_log（操作异常日志） | 16 | id、message_id(UK)、module、operation、description、http_method、request_uri、request_params(text)、exception_type(255)、exception_message(text)、stack_trace(longtext)、operator_id、operator_name、ip、request_id(64)、create_time；索引：uk_message_id、idx_module、idx_operation、idx_exception_type、idx_operator_id、idx_create_time_id、idx_module_create_time_id、idx_request_id |
| access_audit_log（越权/访问审计） | 18 | id、message_id(UK)、user_id、username(50)、access_uri(500,NOT NULL)、http_method、required_perm(100)、ip、user_agent(500)、status_code(int)、execution_time(bigint)、success(tinyint)、log_type(32,默认 ACCESS,取值 ACCESS/AUTH_FAILURE)、service_name(100)、request_id(64)、query_string(text)、error_message(text)、create_time；索引：uk_message_id、idx_user_id、idx_access_uri(255前缀)、idx_required_perm、idx_create_time_id、idx_request_id |
| admin_audit_log（防篡改哈希链） | 12 | id(PK,雪花)、user_id、username(100)、action(50,NOT NULL)、resource(200)、ip_address(100)、user_agent(500)、request_body(text)、response_code(int)、timestamp(datetime,NOT NULL)、prev_hash(64,NOT NULL,首条=GENESIS)、current_hash(64,NOT NULL)；索引：idx_username、idx_action、idx_timestamp、idx_user_id（无 message_id / UK） |
| log_dead_letter（日志死信） | 8 | id(PK,雪花)、topic(100,NOT NULL)、consumer_group(100)、message_body(text)、fail_reason(1000)、create_time、replay_time(datetime,NULL=待重放)、replay_result(200)；索引：idx_topic、idx_create_time（无业务唯一列，重复入库靠 Redis SETNX 去重键兜底） |

另有 1 张调度槽表 sys_scheduler_job_slot（ClusterJobLock 兜底，admin 库字典已有登记，两处 DDL 一致）。数据字典对账：DICTIONARY.md 表清单（17 表）均不含上述 5 张日志表，日志库字段级登记、数据分级标记、孤儿校验均未进入字典（字典尾注已自我声明「待接入后补登」）。
## 5. 配置与部署要点

| 项 | 说明 |
| --- | --- |
| 配置中心 | spring.config.import：optional:nacos:admin-log.yaml + optional:nacos:nacos-common.yaml（Nacos 不可用时以本仓库 application.yaml 兜底启动） |
| Nacos 可覆盖项 | server.port（8085 兜底）、rocketmq.name-server（localhost:9876 兜底）、log.retention-cron（默认 0 30 3 * * ?）、log.retention-days（默认 200，≤0 禁用）、aidemo.audit.verify-cron（默认 0 10 3 * * ?）、aidemo.audit.verify-enabled（默认开）、aidemo.audit.deadletter-replay-perm（默认 log:deadletter:replay）、aidemo.audit.deadletter-operators（默认 admin）、aidemo.cluster.job-lock.enabled |
| 环境变量 | MYSQL_LOG_USER（默认 ai_user_log）、MYSQL_LOG_PASSWORD（必填，application.yaml 兜底为空）、SNOWFLAKE_WORKER_ID（0-31，多副本按实例分配防雪花 ID 冲突）、LOG_DIR（logback 输出目录）；本文档不记录任何密钥值 |
| 数据库连接 | 兜底 jdbc:mysql://localhost:3306/sys_user_log（useUnicode/UTF-8/connectionCollation=utf8mb4_unicode_ci/useSSL=false/serverTimezone=Asia/Shanghai/allowPublicKeyRetrieval=true）；实际连接目标（本地 vs 远端）需运行时核实 |
| RocketMQ | 消费重试次数在各 @RocketMQMessageListener 注解 maxReconsumeTimes 显式声明（3 次）——starter 2.3.2 无 rocketmq.consumer.max-reconsume-times 属性；生产者 group admin-log-producer-group（死信重放 + DLQ 告警） |
| MyBatis | map-underscore-to-camel-case + mapper-locations classpath*:/mapper/**/*.xml；log-impl 走 common DesensitizedSqlLogImpl 时 SQL 日志脱敏 |
| 部署形态 | v2 多模块微服务，api 聚合 POM 构建，spring-boot-maven-plugin 模块级启用，package 产出可直接 java -jar 的可执行 jar |

## 6. 技术指标

> 以下为设计指标与静态参数，未含压测实测数据；消费吞吐为代码内批处理参数推算的设计口径，实际吞吐随库表与消息体大小而变，需压测验证。

| 指标 | 数值 | 出处 |
| --- | --- | --- |
| 服务端口 | 8085（application.yaml 兜底，Nacos 可覆盖） | api/admin-log/src/main/resources/application.yaml |
| 端点规模 | 10 个端点（日志查询 7 + 死信重放 1 + 哈希链审计 2） | 本文 §3 接口清单 |
| 消费者拓扑 | 3 主消费者 + 3 DLQ 消费者（6 个 @RocketMQMessageListener） | api/admin-log/.../consumer/（6 个 Consumer 类） |
| 消费批拉取 | consumeMessageBatchMaxSize=50（CONSUME_BATCH_SIZE，三类主消费者一致），单事务多行插入 | UserOperationLogConsumer.java:54、OperationExceptionLogConsumer.java:45、AccessAuditLogConsumer.java:44 |
| 消费失败重试 | maxReconsumeTimes=3（注解显式声明），3 次后进 %DLQ%{group} | 各 Consumer @RocketMQMessageListener 注解 |
| 吞吐设计口径 | 批拉 50 条 × 单事务多行 insert + 批内 messageId 去重，按批处理减少逐条 insert 开销（单条仅个位数 TPS 的改造前口径见 SysMessageBatchWriter 同源注释）；无压测实测 | 各 Consumer.java 注释、inventory/admin-log.md |
| 幂等机制 | messageId=UUID；批内去重 + INSERT ... ON DUPLICATE KEY UPDATE id=id，三表均有 uk_message_id 唯一键 | ops/mysql/init/03-log-schema.sql、consumer 实现 |
| 哈希链校验分段 | 500 条/段（VERIFY_BATCH_SIZE=500），按 id 升序流式校验，双格式（v1/v2）兼容复核 | api/admin-log/.../service/impl/AuditLogServiceImpl.java:83 |
| 哈希链写入互斥 | 三重保护：JVM synchronized + Redis SETNX 锁（租约 120s，竞争 50×200ms≈10s 有界重试）+ 事务内 FOR UPDATE 链尾行锁 | AuditLogServiceImpl.java、support/AuditChainLock.java:40-42 |
| 哈希链巡检 | 每日 03:10（aidemo.audit.verify-cron 默认 0 10 3 * * ?），默认开启，ClusterJobLock 单节点执行 | task/AuditChainVerifyTask.java:68 |
| 流水清理策略 | 每日 03:30（log.retention-cron），保留 200 天（log.retention-days，≤0 禁用）；每批 2000（BATCH_SIZE），单表单次上限 50 万（MAX_DELETE_PER_RUN=500_000），剩余次日继续 | task/LogRetentionTask.java:31-34、41 |
| 清理范围 | 仅 user_operation_log / access_audit_log / operation_exception_log 三张流水表；admin_audit_log 与 log_dead_letter 不清理 | LogRetentionTask.java:23-24 |
| 操作日志导出上限 | 单次 ≤10000 条（EXPORT_MAX_ROWS=10000；LogController 注释「5 万」为过期注释，以实现为准），keyset 分批每批 500（EXPORT_BATCH_SIZE） | api/admin-log/.../service/impl/UserOperationLogServiceImpl.java:44-47 |
| 死信重放约束 | 单次默认 500 / 上限 1000（REPLAY_DEFAULT_LIMIT/REPLAY_MAX_LIMIT）；重投仅限 3 组固定 topic 白名单；仅待重放态可回填，防并发重复 | api/admin-log/.../service/impl/DeadLetterLogServiceImpl.java:57-58 |
| 死信去重 | messageId 或 topic/group/body SHA-256 摘要 → Redis admin-log:dlq:dedup:* SETNX TTL 7 天（Redis 异常 fail-open） | DeadLetterLogServiceImpl.java |
| 死信体上限 | message_body 截断 60000 字节（MESSAGE_BODY_MAX_BYTES） | DeadLetterLogServiceImpl.java:55 |
| 审计分页钳制 | /api/log/audit-logs 本地钳制 pageNum≥1、pageSize 1–200；其余走 BasePageQuery/PageBounds 双层钳制 | AuditLogController.java、本文 §4.6 |
| 应用日志保留 | logback 按天 + 100MB 滚动，保留 190 天，总量 10GB；ERROR 独立文件同步队列 8192 不丢弃 | api/admin-log/src/main/resources/logback-spring.xml、本文 §4.5 |
| 表规模 | sys_user_log 库业务表 5 张（流水 3 + 哈希链 1 + 死信 1）+ 调度槽表 sys_scheduler_job_slot 1 张，共 6 张 DDL，事实源 ops/mysql/init/03-log-schema.sql | inventory/admin-log.md §4.7 |
| 代码规模 | main 约 40 Java 文件 + 测试 12（controller 3 / consumer 7 / service 5+5 / task 2 / support 4 / entity 8 / mapper 5 / vo 6 / config 2） | inventory/admin-log.md |

## 7. 已知缺口与注意点

| 类别 | 事实 |
| --- | --- |
| 数据字典缺口 | 日志库 sys_user_log 6 表未进入 DICTIONARY.md（待接入后补登）；字段级登记、数据分级、孤儿校验缺失 |
| 无归档机制 | 归档仅依赖保留期删除（200 天），无冷存储/数仓归档 |
| COUNT 不封顶 | 分页 COUNT 准确计算，服务层注释提及上限但当前 XML/实现未封顶 |
| audit-logs 全列查询 | /api/log/audit-logs 为 SELECT *（无 deferred join），大字段 request_body/user_agent 随列表返回 |
| 死信去重 Redis fail-open | admin-log:dlq:dedup:* SETNX 遇 Redis 异常放行落库（保数据不丢，可能短暂重复） |
| 哈希链 v1 存量行 | 2026-11-15 前存量行不重算不迁移，verify 双格式兼容复核 |
| 待运行时核实 | Nacos admin-log.yaml 生效值（端口/中间件地址/retention/verify 参数）、部署清单环境变量（MYSQL_LOG_USER/PASSWORD、SNOWFLAKE_WORKER_ID、LOG_DIR、RocketMQ 开关）、实际数据库连接目标 |

## 8. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-21 | 初版（ADV-35，ADV-39 独立验收 PASS WITH NOTES） |
| v1.1 | 2026-11-21 | 新增「技术指标」章节；表规模口径对齐为 5 业务表 + 1 调度槽表；清理重复段（ADV-41） |

## 9. 事实源

- docs/agents/v1-admin-docs/inventory/admin-log.md（2026-11-21 盘点，主事实源）
- docs/agents/v1-admin-docs/inventory/admin-api.md、admin-gateway.md、common.md（补充上下文：@OperationLog 生产端、网关审计投递、Result/PageResult/切面）
- docs/architecture/data/DICTIONARY.md（日志库登记状态对账）
- 仓库代码复核：api/admin-log/src/main/java/com/aidemo/api/log/controller/LogController.java、AuditLogController.java、DeadLetterController.java、consumer/LogTopics.java、resources/application.yaml、ops/mysql/init/03-log-schema.sql
