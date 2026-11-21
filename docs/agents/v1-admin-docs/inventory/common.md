# common 模块盘点（ai-demo-v2，事实源：v2 当前代码）

盘点日期：2026-11-21。口径：只描述 v2 仓库 common 模块实际代码；v1 参考（C:\Users\Administrator\IdeaProjects4\ai-demo\common）仅用于差异比对。main 源码 39 个 Java 文件 + test 10 个 = 49 个，与预期一致。

## 1. 模块定位

common 不是服务，没有启动类，是所有 admin 侧服务共享的基础库（统一响应/异常、分页、常量、工具类、AOP 审计切面、内部鉴权、集群任务互斥、雪花 ID、SM4 加解密、JWT、日志脱敏、出站 HTTP 规范）。pom 中 spring-boot-maven-plugin 显式 skip，packaging 为 jar。

依赖方（pom 证据，均以 \${project.version} 引用 groupId=ai.demo）：

- api/admin-api/pom.xml：直接依赖 common。
- api/admin-auth/pom.xml：依赖 common，但 exclusion 掉 mybatis-spring-boot-starter 与 spring-boot-starter-jdbc（该服务不直连数据库）。
- api/admin-log/pom.xml：直接依赖 common。
- gateway/admin-gateway/pom.xml：依赖 common，exclusion 掉 spring-boot-starter-web 与 mybatis-spring-boot-starter（WebFlux 网关不吃 Servlet/MyBatis）。

配套约束（源码内 @ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")）：GlobalExceptionHandler、OperationLogAspect、InternalAuthTokenConfig、InternalAuthFilterConfig、ClientIpTrustedProxiesConfig 仅在 Servlet 环境装配；网关只复用工具类与 SecurityProperties，不加载 Servlet 相关组件。

## 2. 包结构分类清单（39 个 main 类，全部列出）

### annotation（1）
- OperationLog.java：审计注解（module/operation/description 三属性），可标注方法或类，是操作日志切面的触发点。

### aspect（1）
- OperationLogAspect.java：@Around 切面，拦截 @OperationLog（方法级或类级），组装含脱敏请求参数、操作人、IP、requestId 的日志 Map，经 RocketMQ 发送；异常路径打 EXCEPTION_LOGGED 标记防止 GlobalExceptionHandler 重复上报。

### auth（2）
- InternalAuthToken.java：服务间内部令牌静态单一持有源，提供 fail-closed 的 trustEnabled/matches（MessageDigest.isEqual 定长比较）。
- InternalAuthTokenConfig.java：启动时从 aidemo.internal-token（宽松绑定含 AIDEMO_INTERNAL_TOKEN 环境变量）装配令牌并写入持有器，不受内部鉴权开关约束。

### cluster（3）
- ClusterJobLock.java：集群定时任务互斥执行器；Redis SETNX 只作前置快路径，正确性由 MySQL 唯一索引（job+slot 时间桶）裁决，Redis 调用全部 500ms 超时降级。
- ClusterJobLockConfig.java：条件装配（StringRedisTemplate 存在且 aidemo.cluster.job-lock.enabled=true，缺省开启），依赖全部走 ObjectProvider 缺件即降级。
- SchedulerSlotStore.java：MySQL 强一致槽位存储（sys_scheduler_job_slot，auto-create 可建表），DuplicateKeyException 即判他节点已执行，表异常自动降级不判重。

### config（3）
- JacksonConfig.java：@Primary ObjectMapper，注册 JavaTimeModule + Long/long→String 序列化（防前端 JS 64 位精度丢失），忽略未知属性、日期不写时间戳。
- SecurityConfig.java：仅 @EnableConfigurationProperties(SecurityProperties.class)。
- SecurityProperties.java：JWT/SM4 密钥与加密开关配置绑定；jwt.secret、sm4Key 无 setter 防止 Nacos 占位值覆盖环境变量，静态块读 JWT_SECRET/SM4_KEY，绑定后校验非空且非公开占位值；另含 SM4 上/下行加密开关、白名单、响应体大小阈值、密码有效期、验证码开关等。

### constant（1）
- CommonConstant.java：通用常量（字符集、200/500/401/403/404 码、默认分页 1/10、MAX_PAGE_SIZE=100）。

### exception（1）
- BusinessException.java：携带 code+message 的运行时业务异常，message 为可直出前端的业务语义文案。

### filter（1）
- InternalAuthFilterConfig.java：Servlet 服务通用内部鉴权过滤器；X-Internal-Token 定长一致或命中 allow-path-prefixes（默认 /actuator,/error）放行，其余 403；默认 fail-closed，显式 enabled=false 仅本地调试并 WARN。

### handler（1）
- GlobalExceptionHandler.java：@RestControllerAdvice 全局异常处理器，Servlet 环境限定；全部异常 HTTP 200 + body code 判业务态，未捕获异常异步发 RocketMQ operation-exception-log 主题。

### http（1）
- RestClients.java：出站 RestClient 统一构造入口，强制显式正数连接/读超时（拒绝 0/负数，防 JDK"0=永不超时"回归）。

### id（2）
- SnowflakeIdConfig.java：按 snowflake.worker-id / snowflake.data-center-id（默认 0）装配生成器 Bean。
- SnowflakeIdGenerator.java：Twitter Snowflake（41 位时间戳 + 5+5 位机器/数据中心 + 12 位序列，EPOCH=2024-01-01），时钟回退抛 IllegalStateException。

### logging（2）
- DesensitizedSqlLogImpl.java：MyBatis Log 实现（log-impl 指定使用），DEBUG/TRACE 输出先过 SqlLogDesensitizer 再委托 Slf4jImpl，warn/error 旁路同样脱敏。
- SqlLogDesensitizer.java：SQL/日志敏感值掩码器（JSON、Map.toString、URL 参数、Bearer/Basic 四类正则，键名包含式匹配，原子组防回溯）。

### result（3）
- Result.java：统一响应体 code/message/data/traceId（SEC-039），静态工厂 success()/error()，withTraceId 链式填充，isSuccess 即 code==200。
- PageResult.java：分页响应体 total/pageNum/pageSize/totalPages/records，静态 of() 自动算总页数。
- BasePageQuery.java：分页查询基类 pageNum 默认 1、pageSize 默认 10；setter 钳制（非法归默认、pageSize 上限 200）。

### util（19）
- ClientIpTrustedProxies.java：可信代理 CIDR 列表静态单一来源；缺省 loopback+RFC1918+169.254/16。
- ClientIpTrustedProxiesConfig.java：启动时把 aidemo.security.client-ip.trusted-proxies 装配进上述持有器（仅 Servlet 环境）。
- IdUtil.java：静态门面，Spring 注入 SnowflakeIdGenerator 后供全仓 nextId()/nextIdStr()。
- IpCidr.java：IPv4 精确/CIDR 前缀匹配（IPv6 仅字面比较），非法条目视为不匹配不抛错。
- JsonMapperFactory.java：手工 JSON 唯一配置入口；create() 不带 Long→String（内部 JSON 保持数值），长整型转字符串只在 HTTP 层。
- JwtService.java：JWT 签发/校验（JJWT，HS512）；密钥取 SecurityProperties 且 SHA-512 派生，原始密钥 <32 字符直接拒绝启动；另可签发 5 分钟数据集上下文短令牌。
- PageBounds.java：分页钳制常量与归一化工具（MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000、默认 1/10），入 SQL 前统一调用防负 offset 与全表拉取。
- PasswordValidator.java：等保三级密码强度校验（≥8 位含大小写/数字/特殊字符，≤128），PASSWORD_REGEX 供 DTO @Pattern 引用。
- SecretCrypto.java：落库敏感字段加密（SM4/CBC/PKCS5 + 随机 IV，密文带 ENCv1: 前缀，兼容历史明文；密钥支持 32 位 hex/16B Base64/16 字符原文，来源如 MONITOR_CHANNEL_SECRET_KEY）。
- SecretMask.java：识别前端回显掩码占位符（全 * 字符串），防止掩码被当真实值落库。
- ServletRequestUtil.java：请求解析工具；校验网关注入身份头 X-User-Id/X-Operator-Id + X-User-Ts/X-User-Sig（HMAC-SHA256(userId:ts, 内部令牌) + 时间窗）后才采信，resolveClientIp 按可信代理门控遍历 XFF，getRequestId 供审计串链。
- Sm4Util.java：SM4 国密加解密（BouncyCastle）；sm-crypto 互通格式 hex(IV)+hex(密文)，requireMac=true 追加 HMAC-SM3 Encrypt-then-MAC（MAC 密钥由主密钥 SM3(key+"aidemo-sm4-mac") 派生，不新增密钥）。
- SqlLikeEscape.java：LIKE 模糊查询 %/_/\\ 预转义，配套 Mapper ESCAPE '\\'，仅限模糊字段且不得叠加调用。
- StringUtil.java：isEmpty/isNotEmpty/isBlank/isNotBlank 等轻量字符串判断。
- ThrowableTextUtil.java：异常消息截断与堆栈转字符串（堆栈 2000 字符封顶），日志埋点共用。
- TimeZones.java：统一业务时区常量 ZoneId CN=Asia/Shanghai，LocalDateTime.now() 必须显式传入。
- TlsSupport.java：终端设备链路 TLS；默认系统信任库严格校验，自签设备经 truststore 注入，仅 TERMINAL_TLS_INSECURE=true 显式回退信任所有并告警。

test 10 个：InternalAuthFilterConfigTest、RestClientsTest、SqlLogDesensitizerTest、ResultTraceIdTest、IpCidrTest、JsonMapperFactoryTest、ServletRequestUtilTest、Sm4UtilMacTest、SqlLikeEscapeTest、ThrowableTextUtilTest（安全/边界行为均有测试锚点）。

## 3. 关键机制细节

### 统一响应与码表（Result + GlobalExceptionHandler + CommonConstant）

所有异常 HTTP 状态均为 200，前端以 body.code 判业务态。实际码值：

| code | 含义 | 产生处 |
|---|---|---|
| 200 | 操作成功 | Result.success() |
| 400 | 参数校验/绑定失败、唯一键冲突、上传超限 | GlobalExceptionHandler 各专项 handler |
| 404 | 路由不存在/HTTP 方法不支持（NoResourceFound/NoHandlerFound/MethodNotSupported） | handleNotFound |
| 401/403 | 未授权/禁止访问（常量预留，实际由网关与各过滤器直出） | CommonConstant |
| 500 | 未知系统异常（返回固定文案"系统繁忙，请稍后重试"，e.getMessage() 不外泄） | handleException |
| 业务自定义 | BusinessException(code,message) 直出，message 为业务语义 | 各服务 throw |

异常返回结构：{code, message, data:null, traceId}。traceId 优先 MDC "traceId"（micrometer-tracing/Brave），回退请求头 X-Request-Id（截 64 字符），由 GlobalExceptionHandler 统一填充。未捕获异常同时发 RocketMQ operation-exception-log（含 messageId 幂等、operation 解析优先 @OperationLog.operation() → springdoc @Operation.summary() → Bean#方法名），并检查 OperationLogAspect 的 EXCEPTION_LOGGED 标记防重复。

### 分页参数约定

- 入参继承 BasePageQuery（pageNum=1、pageSize=10，setter 钳制 pageSize≤200）；SQL 侧再经 PageBounds 归一化（MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000）。两层阈值并存：BasePageQuery 是 DTO 层防呆，PageBounds 是 SQL 拼接前最终防线，调用方一律先归一化再拼 LIMIT/OFFSET。
- 返回统一 PageResult（total/pageNum/pageSize/totalPages/records）。
- 注意 CommonConstant.MAX_PAGE_SIZE=100 与 PageBounds.MAX_PAGE_SIZE=500 数值不同，前者是旧常量，后者是等保整改后的实际钳制上限。

### MyBatis 相关

common 不提供拦截器/字段自动填充/逻辑删除等 MetaObjectHandler；提供的是日志层能力：mybatis.configuration.log-impl 指定 com.aidemo.common.logging.DesensitizedSqlLogImpl，SQL 与参数日志输出前经 SqlLogDesensitizer 掩码（password/secret/token/apikey/accesskey/authorization/privatekey 键名族包含匹配，Bearer/Basic、URL 参数、Map.toString 均覆盖）。ID 生成走雪花（SnowflakeIdGenerator/IdUtil），非 MyBatis 内置。

### Redis key 约定（ClusterJobLock）

仅集群互斥场景使用 Redis（common 内 Redis 依赖为 optional，不向下游传递）：

| key 前缀 | 用途 |
|---|---|
| cluster:job:leader:{job} | runIfLeader 领导租约（弱一致，仅 Redis） |
| cluster:job:slot:{job} | 时间桶占用快路径标记（正确性以 MySQL sys_scheduler_job_slot 唯一索引为准） |
| cluster:job:running:{job} | 运行中重入锁（token 持有者续租/释放，Lua 脚本保证原子） |

租约 2~30 分钟；Redis 调用统一 500ms 超时 + 固定 2 线程池，超时/不可用一律降级数据库裁决，数据库也不可用时放行并 WARN（可用性优先）。

### 加解密与密钥管理（只写存在性，不写密钥值）

- JWT：JwtService + SecurityProperties，密钥仅来自环境变量 JWT_SECRET（≥32 字符，SHA-512 派生 HS512），拒绝公开占位值；Nacos 中 jwt.secret 字段因无 setter 不会覆盖环境变量。
- SM4 传输/存储：SecurityProperties 密钥仅来自环境变量 SM4_KEY；Sm4Util 为 SM4/CBC/PKCS5Padding + BouncyCastle，随机 IV；Encrypt-then-MAC 开关（requireSm4Mac）下报文追加 HMAC-SM3，MAC 密钥由主密钥派生无需单独管理。网关上下行加密开关与白名单在 SecurityProperties（sm4ResponseEncryption、sm4WhitelistPaths 等）。
- 落库凭据加密：SecretCrypto，SM4/CBC + 随机 IV，密文带 ENCv1: 前缀兼容历史明文，密钥支持 32hex/16B Base64/16 字符原文，来源如 MONITOR_CHANNEL_SECRET_KEY。
- 内部服务间令牌：InternalAuthToken 单源（aidemo.internal-token / AIDEMO_INTERNAL_TOKEN），fail-closed，身份头配 HMAC-SHA256 签名 + 时间窗校验。

## 4. 对外提供的注解/切面与使用方

@OperationLog + OperationLogAspect 是 common 对外最核心的横切能力，rg 证据（main 源码，不含 test），标注方覆盖三个业务服务：

- admin-api：SysUserController、SysRoleController、SysRoleGroupController、SysPermissionController、SysMenuController、SysDepartmentController、SysDepartmentImportController、SysConfigController、SysMessageController、SysUserSkinPreferenceController、SysUserImportController、TotpController、DormantAccountTask（任务也审计）。
- admin-auth：AuthController。
- admin-log：LogController、AuditLogController、DeadLetterController、UserOperationLogServiceImpl（服务层亦标注）。

消费链路：切面发 RocketMQ 操作日志 → admin-log 的 UserOperationLogConsumer 消费落库（UserOperationLogMapper.xml/entity 对应）；GlobalExceptionHandler 兜底发 operation-exception-log。SM4/JwtService/PageBounds/SecretCrypto/SqlLikeEscape/ClusterJobLock 等工具亦被 admin-api（TotpService、SysUserServiceImpl 等）与 admin-gateway（Sm4DecryptFilter/Sm4ResponseEncryptFilter）直接引用。

## 5. 与 v1 的差异线索

逐文件内容级 diff（git diff --no-index v1/common/src v2/common/src）结论：src/main 与 src/test 全部 49 个 Java 文件内容完全一致，仅换行符差异；差异只在构建产物与父坐标：

- v1 仓库 common 带 target/（class、jacoco 报告等构建产物），v2 已全部剔除。
- pom.xml 唯一实质差异是父坐标：v1 groupId=com / version=0.0.1-SNAPSHOT；v2 groupId=ai.demo / version=1.0-SNAPSHOT 并显式 relativePath 指向根 pom（配合 v2 多模块化，ADV-13）。
- 即 common 本身尚未做 v2 化改造，属于"原样平移"状态；上述 Spring Boot 4/Jackson 版本语义、模块坐标等潜在适配点，是后续 v2 演进的候选工作面（当前以可编译运行的实际状态为准）。
