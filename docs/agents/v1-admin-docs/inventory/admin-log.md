# admin-log 模块盘点（ai-demo-v2）

> 盘点日期：2026-11-21 · 事实源：`api/admin-log`（v2 当前代码）· v1 参考（只读）：`C:\Users\Administrator\IdeaProjects4\ai-demo\api\admin-log`
> 本文件为后续需求/产品/技术文档的事实基础，仅记录代码现状，不含设计建议。

## 1. 模块职责概述

- **服务定位**：日志收集与审计服务（操作日志 / 异常日志 / 访问审计 / 死信管理），RocketMQ 消费方 + 日志查询 API 提供方。
- **启动类**：`com.aidemo.api.log.UserLogApplication`，扫描 `com.aidemo.api.log` + `com.aidemo.common`，启用 Nacos 注册发现、定时任务（`@EnableScheduling`）。
- **端口 / 上下文路径**：`server.port=8085`（application.yaml 兜底值，Nacos `admin-log.yaml` 优先级更高可覆盖）；未配置 `server.servlet.context-path`，接口以 `/api/log/**` 为路径前缀，经网关路由。
- **网关路由**：`gateway/admin-gateway` 的 `application.yaml` 中路由 id `admin-log` → `lb://admin-log`，匹配 `Path=/api/log/**`。
- **依赖中间件**：
  - MySQL：专用日志库 `sys_user_log`（连接串 `jdbc:mysql://localhost:3306/sys_user_log`，账号默认 `ai_user_log`）；
  - RocketMQ：`rocketmq.name-server: localhost:9876` 兜底（Nacos 覆盖）；生产者 group `admin-log-producer-group`（死信重放 + DLQ 告警用）；
  - Redis：审计哈希链写锁（`AuditChainLock`）、死信去重 SETNX、权限快照校验、`ClusterJobLock` 定时任务互斥；
  - Nacos：配置中心 + 注册中心；
  - Zipkin/Brave 链路追踪、Actuator + Micrometer Prometheus（`/actuator/prometheus`）。
- **日志采集方式**：本服务自身不直接采日志。写入链路为「生产端异步发 RocketMQ → admin-log 消费者批量落库」，三类日志均无 HTTP 写入接口；查询接口直接读库。详见第 3 节。
- **技术栈要点**：Spring Boot 4 + Spring Cloud Alibaba + 原生 MyBatis（非 Plus）+ rocketmq-spring-boot-starter 2.3.2 + EasyExcel（导出）+ Testcontainers（集成测试）。雪花 ID worker-id 经 `SNOWFLAKE_WORKER_ID` 环境变量按实例分配。
- **代码规模**：主代码约 40 个 Java 文件（controller 3 / consumer 7 / service 5+5 / task 2 / support 4 / entity 8 / mapper 5 / vo 6 / config 2），测试 12 个文件，全模块约 70 个文件。

## 2. Controller 清单与全部端点

统一响应包装 `Result` / `PageResult`（common 模块）。权限说明：「网关鉴权」指请求须经 admin-gateway 鉴权链（JWT + 权限快照校验），`X-Operator-Id` / `X-Operator-Name` / `X-User-Id` / `X-Username` 为网关注入的可信头，服务不重复校验 JWT。

### 2.1 LogController（`/api/log`）

| HTTP 方法 | 完整路径 | 功能 | 权限要求 | 备注 |
|---|---|---|---|---|
| GET | /api/log/operation/page | 分页查询操作日志 | 网关鉴权（服务内无注解校验，api_path 授权在网关侧） | 筛选：module/operatorName/status/startTime/endTime/keyword |
| POST | /api/log/operation/detail | 操作日志详情（含 request_params/error_msg 大字段） | 网关鉴权 | 请求体 `{"id": ...}`（IdSo）；URL 去 ID 契约：原 GET /operation/{id} 翻转 |
| GET | /api/log/operation/export | 导出操作日志 Excel（EasyExcel 流式写 response） | 网关鉴权 + `@OperationLog(module="日志管理", operation="导出操作日志")` 审计 | 单次上限 10000 条，keyset 分批（每批 500），公式注入中和，文件名 操作日志_yyyyMMddHHmmss.xlsx |
| GET | /api/log/exception/page | 分页查询异常日志 | 网关鉴权 | 筛选：module/operatorName/exceptionType/startTime/endTime/keyword |
| POST | /api/log/exception/detail | 异常日志详情（含 stack_trace） | 网关鉴权 | 请求体 `{"id": ...}` |
| GET | /api/log/access/page | 分页查询访问审计日志 | 网关鉴权 | 筛选：username/accessUri/keyword/startTime/endTime |
| POST | /api/log/access/detail | 访问审计详情（预留，前端暂无详情弹窗） | 网关鉴权 | 请求体 `{"id": ...}` |

注意：page / detail 查询接口有意不加 `@OperationLog`（避免「查日志产生日志」自反馈放大哈希链争抢，SEC-021/SEC-006 整改口径）；export 例外，保留审计注解。

### 2.2 DeadLetterController（`/api/log/dead-letter`）

| HTTP 方法 | 完整路径 | 功能 | 权限要求 | 备注 |
|---|---|---|---|---|
| POST | /api/log/dead-letter/replay | 死信重放：把 log_dead_letter 待重放记录重投回原业务主题，补录丢失的日志流水 | 双层：①网关 api_path 放行；②服务内 `DeadLetterReplayPermissionGuard` 二次校验（权限编码 `log:deadletter:replay`，配置项 `aidemo.audit.deadletter-replay-perm`；或运维白名单 `aidemo.audit.deadletter-operators`，默认 admin；fail-closed 403） | 请求体可省略（= 全部待重放）；支持 consumerGroup/startTime/limit（默认 500，上限 1000）；操作审计注解（module=日志管理, operation=死信重放）；操作人取网关注入头 |

Guard 校验顺序：先用户名白名单（不依赖 Redis），再 Redis 权限快照 `auth:permissions:{userId}.permCodes`；快照缺失 / Redis 异常一律拒绝。权限种子：`mysql/migration/20261115-admin-log-dlq-perm.sql`。

### 2.3 AuditLogController（`/api/log/audit-logs`）

| HTTP 方法 | 完整路径 | 功能 | 权限要求 | 备注 |
|---|---|---|---|---|
| GET | /api/log/audit-logs | 分页查询审计日志（哈希链表） | 网关鉴权 | 参数 username/action/pageNum/pageSize；本地钳制 pageNum≥1、pageSize 1–200 |
| GET | /api/log/audit-logs/verify | 校验审计日志哈希链完整性（等保 2.0 三级安全审计） | 网关鉴权 | 校验失败返回 code=500 + 断链定位信息；每日巡检由 AuditChainVerifyTask 承担，本端点供手工触发 |

## 3. 日志写入链路

### 3.1 生产端（admin-log 之外）

| 生产方 | 位置 | 主题 | 触发条件 |
|---|---|---|---|
| 操作日志 + 异常日志 | common/aspect/OperationLogAspect（AOP 切面，方法级/类级 `@OperationLog`；`@ConditionalOnClass`(Servlet)，WebFlux 网关自动跳过） | user-operation-log（操作）/ operation-exception-log（异常） | 方法执行后异步 asyncSend；失败路径 status=0 操作日志 + 非 BusinessException 才发异常日志；RocketMQTemplate 缺失（`@Autowired(required=false)`）时 debug 日志静默跳过 |
| 未捕获异常兜底 | common/handler/GlobalExceptionHandler | operation-exception-log | 切面未发异常日志时补发（`EXCEPTION_LOGGED` attr 防重）；BusinessException 与 404 不进异常管道 |
| 访问审计日志 | gateway/admin-gateway/filter/GlobalLogFilter（order = HIGHEST_PRECEDENCE+4，位于鉴权后） | access-audit-log | 每个请求终态（doFinally 含 error 信号）异步投递；OPTIONS 与 /actuator（精确及子路径）跳过；查询串脱敏（token/password/pwd/passcode/secret/authorization 等 → ***） |
| 访问审计重试补偿 | gateway/filter/AuditLogSender | access-audit-log | MQ 发送失败入有界内存队列（10000）重试（5s 间隔，单条 ≤5 次，单轮 ≤500），超限丢弃并 60s 节流告警 |

生产端共性：消息体含 `messageId=UUID`（消费端幂等键）、`requestId`（网关 X-Request-Id，审计串链）；操作日志参数递归脱敏（password/secret/token/credential/apikey → ******，phone/email/idcard/bankcard → 部分打码）+ CRLF 清洗。

### 3.2 消费端（admin-log）

- 三主消费者（`RocketMQListener<String>`，批拉取 consumeMessageBatchMaxSize=50，maxReconsumeTimes=3）：
  - UserOperationLogConsumer（topic user-operation-log，group user-operation-log-group）：解析 → 批内 messageId 去重 → 实体截断（TruncateUtil 按列宽）→ saveBatch 单事务多行插入（`INSERT ... ON DUPLICATE KEY UPDATE id=id` 幂等，0 行 = 整批重复按成功处理）；安全关键模块（用户/角色/角色组/权限/菜单/部门管理，含 login/logout）的非查询操作同步写等保审计哈希链（AuditLogService.saveBatch）；审计链写失败时原始消息体逐条落死信表（可经重放接口补录）。
  - OperationExceptionLogConsumer（topic operation-exception-log，group operation-exception-log-group）：同上幂等落库，无审计链联动。
  - AccessAuditLogConsumer（topic access-audit-log，group access-audit-log-group）：同上幂等落库；access_uri 列宽 500。
+ 三个 DLQ 消费者（topic `%DLQ%{业务组}`，group `{业务组}-dlq-group`，maxReconsumeTimes=3）：死信体落 log_dead_letter（recordOrThrow 失败抛出触发 RECONSUME_LATER）+ 经 DlqAlertSender 投 monitor-alert-event 生成站内 HIGH 告警（source=admin-log, alertType=DLQ_DEAD_LETTER）。
- 消息格式兼容：String 监听 + splitMessages() 双格式分流（[ 开头按 JSON 数组逐元素，{ 开头包装单元素批），兼容 common 切面的单对象发送与批量发送方；poison message（反序列化失败）不阻塞整批，直接落死信表。
- 消费失败路径：落库异常抛 BusinessException → RocketMQ 重试 3 次 → `%DLQ%{group}` → DLQ 消费者落库 + 告警。
- 审计哈希链写入互斥（AuditLogServiceImpl.saveBatch）三重保护：①JVM synchronized（单实例）；②跨进程 AuditChainLock（Redis SETNX 命名锁，fail-closed：Redis 异常抛出中止本轮写入交 MQ 重试；租约 120s；竞争 50×200ms≈10s 有界重试）；③事务内 `selectLastHash ... FOR UPDATE` 链尾行锁（空表锁不到行，first-insert 由 Redis 锁兜底）；TransactionTemplate 保证锁包住整个事务（提交后释放）。哈希输入 = id+userId+username+action+resource+ipAddress+userAgent+requestBody+responseCode+timestamp(截断秒)+prevHash，SHA-256；2026-11-15 起新行用 v2 长度前缀格式（len:segment|），存量 v1 行不重算不迁移，verify 双格式兼容复核。
- 死信重放（DeadLetterLogServiceImpl.replayPending）：待重放 = replay_time IS NULL 且非 poison（fail_reason 不以「JSON反序列化失败 / 批量JSON解析失败」开头）；按消费组→原主题白名单（3 组固定映射）syncSend 重投；成功回填 replay_time/replay_result（仅待重放态可标记，防并发重复）；发送失败条数计入 result.failed 可再次重放。死信落库去重：messageId 或 topic|group|body SHA-256 摘要 → Redis `admin-log:dlq:dedup:*` SETNX（TTL 7 天；Redis 异常 fail-open 放行落库）。

### 3.3 存储表与字段（DDL 事实源 ops/mysql/init/03-log-schema.sql，测试基线 src/test/resources/sql/init-log.sql）

数据库名 `sys_user_log`（独立日志库，admin 平台库 17 表之外的独立 schema）。

- user_operation_log（用户操作日志表，16 列）：id(PK,雪花)、message_id(UK,varchar40)、module(50)、operation(50)、description(255)、http_method(10)、request_uri(255)、request_params(text)、execution_time(bigint)、status(tinyint, 0失败/1成功)、error_msg(text)、operator_id(bigint)、operator_name(50)、ip(50)、request_id(64)、create_time(datetime)。索引：uk_message_id、idx_module、idx_create_time_id、idx_operator_name、idx_module_create_time、idx_status_create_time_id、idx_module_create_time_id、idx_request_id。
- operation_exception_log（操作异常日志表，16 列）：id、message_id(UK)、module、operation、description、http_method、request_uri、request_params(text)、exception_type(255)、exception_message(text)、stack_trace(longtext)、operator_id、operator_name、ip、request_id(64)、create_time。索引：uk_message_id、idx_module、idx_operation、idx_exception_type、idx_operator_id、idx_create_time_id、idx_module_create_time_id、idx_request_id。
- access_audit_log（越权日志表，18 列）：id、message_id(UK)、user_id、username(50)、access_uri(500,NOT NULL)、http_method、required_perm(100)、ip、user_agent(500)、status_code(int)、execution_time(bigint)、success(tinyint)、log_type(32,默认 ACCESS,取值 ACCESS/AUTH_FAILURE)、service_name(100)、request_id(64)、query_string(text)、error_message(text)、create_time。索引：uk_message_id、idx_user_id、idx_access_uri(255前缀)、idx_required_perm、idx_create_time_id、idx_request_id。
- admin_audit_log（审计日志表-防篡改哈希链，12 列）：id(PK,雪花)、user_id、username(100)、action(50,NOT NULL)、resource(200)、ip_address(100)、user_agent(500)、request_body(text)、response_code(int)、timestamp(datetime,NOT NULL)、prev_hash(64,NOT NULL,首条=GENESIS)、current_hash(64,NOT NULL)。索引：idx_username、idx_action、idx_timestamp、idx_user_id（无 message_id / UK）。
- log_dead_letter（日志死信表，8 列）：id(PK,雪花)、topic(100,NOT NULL)、consumer_group(100)、message_body(text)、fail_reason(1000)、create_time、replay_time(datetime,NULL=待重放)、replay_result(200)。索引：idx_topic、idx_create_time（无业务唯一列，重复入库靠 Redis SETNX 去重键兜底）。

### 3.4 清理 / 归档策略

- 流水清理（LogRetentionTask）：`@Scheduled(cron=${log.retention-cron:0 30 3 * * ?})` 每日 03:30；保留期 `log.retention-days`（代码默认 200 天，等保 >6 个月法定留存；≤0 禁用）；范围仅 user_operation_log / access_audit_log / operation_exception_log 三张流水表，admin_audit_log（等保哈希链）与 log_dead_letter 不参与清理；分批删除（每批 2000，单表单次上限 50 万，剩余次日继续）；ClusterJobLock.runOnce（Redis 主 + 数据库 sys_scheduler_job_slot 唯一索引兜底）保证集群单节点执行。
- 哈希链巡检（AuditChainVerifyTask）：`@Scheduled(cron=${aidemo.audit.verify-cron:0 10 3 * * ?})` 每日 03:10（错开清理窗口）；开关 `aidemo.audit.verify-enabled`（默认开）；分段流式校验（每段 500 条，按 id 升序）；断链 / 篡改时 ERROR 日志含 failedAt 定位供告警采集；异常全捕获保证槽位必达 DONE。
- 应用日志（logback）：控制台 + 全量滚动文件（按天 + 100MB，保留 190 天，总量 10GB）+ ERROR 独立文件（同步队列 8192，neverBlock=false 审计证据不丢）；LOG_DIR 环境变量控制输出目录。
- 无归档到冷存储 / 数仓的机制（归档仅依赖保留期删除）。

## 4. 查询能力

| 能力维度 | 操作日志 | 异常日志 | 访问审计 | 审计哈希链 |
|---|---|---|---|---|
| 分页 | pageNum≤2000 钳制 + pageSize 钳制（BasePageQuery） | 同左 | 同左 | 本地钳制 pageNum≥1、pageSize 1–200 |
| 筛选条件 | module(精确)、operatorName(模糊)、status(精确)、startTime/endTime、keyword(模糊: operation/description/request_uri) | module(精确)、operatorName(模糊)、exceptionType(模糊)、startTime/endTime、keyword(模糊: operation/description/request_uri/exception_type) | username(模糊)、accessUri(模糊)、startTime/endTime、keyword(模糊: access_uri/username/ip/required_perm/service_name) | username(模糊)、action(精确) |
| 排序 | create_time DESC, id DESC | 同左 | 同左 | id DESC |
| 大字段策略 | 列表不含 request_params/error_msg（deferred join 分页 + 详情按 id 取全列） | 列表不含 request_params/exception_message/stack_trace | 列表不含 query_string/error_message | 全列返回（SELECT *，无 deferred join） |
| COUNT | 准确 COUNT（不封顶；服务层注释提及上限但当前 XML/实现未封顶） | 同左 | 同左 | 准确 COUNT |
| LIKE 转义 | operatorName/keyword 预转义 %/_/\（COD-SQL-04，XML ESCAPE '\'） | operatorName/exceptionType/keyword 同左 | username/accessUri/keyword 同左 | username 同左 |
| 导出 | EasyExcel 流式写 response（xlsx，单次 ≤10000 条，keyset 分批 500，不含 TEXT 大字段，公式注入中和，列=模块/操作/描述/请求方法/请求URI/操作人/耗时/状态/IP/时间） | 无导出 | 无导出 | 无导出 |

补充：keyword 均不进 TEXT/LONGTEXT 大字段列（防大字段 LIKE 全扫）。

## 5. 数据表与索引（对照 DICTIONARY.md）

- admin 平台库数据字典（docs/architecture/data/DICTIONARY.md，dict-v1.0.0-20261121）只覆盖 admin 库 17 张表，未登记日志库 `sys_user_log` 的表；DICTIONARY 明确标注「日志库 sys_user_log 待接入后补登」。
- 本模块 5 张业务表 + 1 张调度槽表（sys_scheduler_job_slot，ClusterJobLock 兜底，admin 库字典已有登记，两处 DDL 一致）：
  - user_operation_log / operation_exception_log / access_audit_log / admin_audit_log / log_dead_letter —— 全部在 sys_user_log 库，列定义与索引见 ops/mysql/init/03-log-schema.sql（v2 初始化包），明细见本文档第 3.3 节。
- 对账结果：DICTIONARY 表清单（17 表）均不含上述 5 张日志表。
- 差距提示：日志库表结构与索引的字段级登记、数据分级标记、孤儿校验均未进入 DICTIONARY，属字典未覆盖区域（字典尾注已自我声明「待接入后补登」）。

## 6. 与 v1 的差异线索

- 源码同源：v1 与 v2 的 api/admin-log 源文件（Java/XML/YAML/SQL/测试）经 git diff --no-index 对比内容零差异；唯一差异是 pom.xml 的坐标（parent groupId com:0.0.1-SNAPSHOT → ai.demo:1.0-SNAPSHOT + relativePath），对应 v2 独立仓库 beanchan123321/ai-demo-v2（main 分支）。
- 构建产物未迁移：v1 目录下的 target/（jar、jacoco、报告）、logs/（运行日志、gz 归档）未进 v2；v2 仓库保持源码级干净。
- 架构位置变化：v1 为 IdeaProjects4/ai-demo 单仓多模块；v2 为多模块微服务形态（ADV-13 拍板），admin-log 随 api 聚合 POM 构建，spring-boot-maven-plugin 模块级启用（package 产出可直接 java -jar 的可执行 jar）。
- 数据字典登记状态：v1 库导出（2026-11-21，ADV-13）仅登记 admin 平台库 17 表，日志库 sys_user_log 6 表「待接入后补登」——v1 运行库日志表结构已存在但 v2 字典尚未覆盖。
- 其余待核实项（代码层无法确认，需运行时核实）：Nacos admin-log.yaml 运行时配置（端口 / 中间件地址 / retention / verify 参数生效值）、部署清单中 admin-log 的环境变量（MYSQL_LOG_USER / MYSQL_LOG_PASSWORD / SNOWFLAKE_WORKER_ID / LOG_DIR / RocketMQ 开关）、数据库实际连接目标（本地 vs 远端）。
