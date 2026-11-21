# common 技术开发文档

> 版本：v1.0 · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先；已通过独立验收（PASS WITH NOTES，2026-11-21）。
> 事实源：docs/agents/v1-admin-docs/inventory/common.md（盘点 2026-11-21）+ 仓库代码复核（main=39 / test=10 / util 包=17，与盘点分类清单一一致；盘点标题处「19 个工具」为笔误，本文按实际 17 个工具类记述）。

## 1. 模块定位

common 不是服务，没有启动类，是所有 admin 侧服务共享的基础库（统一响应/异常、分页、常量、工具类、AOP 审计切面、内部鉴权、集群任务互斥、雪花 ID、SM4 加解密、JWT、日志脱敏、出站 HTTP 规范）。packaging 为 jar，pom 中 spring-boot-maven-plugin 显式 skip。

依赖方（pom 证据，均以 ${project.version} 引用，groupId=ai.demo）：

| 依赖方 | 引用方式 | 备注 |
| --- | --- | --- |
| api/admin-api | 直接依赖 common | 本文档主消费方 |
| api/admin-auth | 依赖 common，exclusion 掉 mybatis-spring-boot-starter 与 spring-boot-starter-jdbc | 该服务不直连数据库 |
| api/admin-log | 直接依赖 common | — |
| gateway/admin-gateway | 依赖 common，exclusion 掉 spring-boot-starter-web 与 mybatis-spring-boot-starter | WebFlux 网关不吃 Servlet/MyBatis |

配套约束（源码内 @ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")）：GlobalExceptionHandler、OperationLogAspect、InternalAuthTokenConfig、InternalAuthFilterConfig、ClientIpTrustedProxiesConfig 仅在 Servlet 环境装配；网关只复用工具类与 SecurityProperties，不加载 Servlet 相关组件。

## 2. 包结构分类（39 个 main 类，全部列出）

> 行数口径：main 39 + test 10 = 49 个 Java 文件。util 包实际 17 个类（盘点正文分类清单即 17 项）。

### 2.1 注解与切面

| 类 | 一句话职责 |
| --- | --- |
| annotation/OperationLog | 审计注解（module/operation/description 三属性），可标注方法或类，是操作日志切面的触发点 |
| aspect/OperationLogAspect | @Around 切面，拦截 @OperationLog，组装含脱敏请求参数、操作人、IP、requestId 的日志 Map，经 RocketMQ 发送；异常路径打 EXCEPTION_LOGGED 标记防止 GlobalExceptionHandler 重复上报 |

### 2.2 内部鉴权（auth）

| 类 | 一句话职责 |
| --- | --- |
| auth/InternalAuthToken | 服务间内部令牌静态单一持有源，提供 fail-closed 的 trustEnabled/matches（MessageDigest.isEqual 定长比较） |
| auth/InternalAuthTokenConfig | 启动时从 aidemo.internal-token（宽松绑定含 AIDEMO_INTERNAL_TOKEN 环境变量）装配令牌并写入持有器，不受内部鉴权开关约束 |

### 2.3 集群互斥（cluster）

| 类 | 一句话职责 |
| --- | --- |
| cluster/ClusterJobLock | 集群定时任务互斥执行器；Redis SETNX 只作前置快路径，正确性由 MySQL 唯一索引（job+slot 时间桶）裁决，Redis 调用全部 500ms 超时降级 |
| cluster/ClusterJobLockConfig | 条件装配（StringRedisTemplate 存在且 aidemo.cluster.job-lock.enabled=true，缺省开启），依赖全部走 ObjectProvider 缺件即降级 |
| cluster/SchedulerSlotStore | MySQL 强一致槽位存储（sys_scheduler_job_slot，auto-create 可建表），DuplicateKeyException 即判他节点已执行，表异常自动降级不判重 |

### 2.4 配置（config）

| 类 | 一句话职责 |
| --- | --- |
| config/JacksonConfig | @Primary ObjectMapper，注册 JavaTimeModule + Long/long→String 序列化（防前端 JS 64 位精度丢失），忽略未知属性、日期不写时间戳 |
| config/SecurityConfig | 仅 @EnableConfigurationProperties(SecurityProperties.class) |
| config/SecurityProperties | JWT/SM4 密钥与加密开关配置绑定；jwt.secret、sm4Key 无 setter 防止 Nacos 占位值覆盖环境变量，静态块读 JWT_SECRET/SM4_KEY，绑定后校验非空且非公开占位值；另含 SM4 上/下行加密开关、白名单、响应体大小阈值、密码有效期、验证码开关等 |

### 2.5 常量与异常

| 类 | 一句话职责 |
| --- | --- |
| constant/CommonConstant | 通用常量（字符集、200/500/401/403/404 码、默认分页 1/10、MAX_PAGE_SIZE=100） |
| exception/BusinessException | 携带 code+message 的运行时业务异常，message 为可直出前端的业务语义文案 |

### 2.6 内部鉴权过滤器（filter）

| 类 | 一句话职责 |
| --- | --- |
| filter/InternalAuthFilterConfig | Servlet 服务通用内部鉴权过滤器；X-Internal-Token 定长一致或命中 allow-path-prefixes（默认 /actuator,/error）放行，其余 403；默认 fail-closed，显式 enabled=false 仅本地调试并 WARN |

### 2.7 全局异常（handler）

| 类 | 一句话职责 |
| --- | --- |
| handler/GlobalExceptionHandler | @RestControllerAdvice 全局异常处理器（Servlet 环境限定）；全部异常 HTTP 200 + body code 判业务态，未捕获异常异步发 RocketMQ operation-exception-log 主题 |

### 2.8 出站 HTTP（http）

| 类 | 一句话职责 |
| --- | --- |
| http/RestClients | 出站 RestClient 统一构造入口，强制显式正数连接/读超时（拒绝 0/负数，防 JDK「0=永不超时」回归） |

### 2.9 ID 生成（id）

| 类 | 一句话职责 |
| --- | --- |
| id/SnowflakeIdConfig | 按 snowflake.worker-id / snowflake.data-center-id（默认 0）装配生成器 Bean |
| id/SnowflakeIdGenerator | Twitter Snowflake（41 位时间戳 + 5+5 位机器/数据中心 + 12 位序列，EPOCH=2024-01-01），时钟回退抛 IllegalStateException |

### 2.10 日志（logging）

| 类 | 一句话职责 |
| --- | --- |
| logging/DesensitizedSqlLogImpl | MyBatis Log 实现（log-impl 指定使用），DEBUG/TRACE 输出先过 SqlLogDesensitizer 再委托 Slf4jImpl，warn/error 旁路同样脱敏 |
| logging/SqlLogDesensitizer | SQL/日志敏感值掩码器（JSON、Map.toString、URL 参数、Bearer/Basic 四类正则，键名包含式匹配，原子组防回溯） |

### 2.11 统一响应（result）

| 类 | 一句话职责 |
| --- | --- |
| result/Result | 统一响应体 code/message/data/traceId（SEC-039），静态工厂 success()/error()，withTraceId 链式填充，isSuccess 即 code==200 |
| result/PageResult | 分页响应体 total/pageNum/pageSize/totalPages/records，静态 of() 自动算总页数 |
| result/BasePageQuery | 分页查询基类 pageNum 默认 1、pageSize 默认 10；setter 钳制（非法归默认、pageSize 上限 200） |

### 2.12 工具类（util，17 个）

| 类 | 一句话职责 |
| --- | --- |
| util/ClientIpTrustedProxies | 可信代理 CIDR 列表静态单一来源；缺省 loopback + RFC1918 + 169.254/16 |
| util/ClientIpTrustedProxiesConfig | 启动时把 aidemo.security.client-ip.trusted-proxies 装配进上述持有器（仅 Servlet 环境） |
| util/IdUtil | 静态门面，Spring 注入 SnowflakeIdGenerator 后供全仓 nextId()/nextIdStr() |
| util/IpCidr | IPv4 精确/CIDR 前缀匹配（IPv6 仅字面比较），非法条目视为不匹配不抛错 |
| util/JsonMapperFactory | 手工 JSON 唯一配置入口；create() 不带 Long→String（内部 JSON 保持数值），长整型转字符串只在 HTTP 层 |
| util/JwtService | JWT 签发/校验（JJWT，HS512）；密钥取 SecurityProperties 且 SHA-512 派生，原始密钥 <32 字符直接拒绝启动；另可签发 5 分钟数据集上下文短令牌 |
| util/PageBounds | 分页钳制常量与归一化工具（MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000、默认 1/10），入 SQL 前统一调用防负 offset 与全表拉取 |
| util/PasswordValidator | 等保三级密码强度校验（≥8 位含大小写/数字/特殊字符，≤128），PASSWORD_REGEX 供 DTO @Pattern 引用 |
| util/SecretCrypto | 落库敏感字段加密（SM4/CBC/PKCS5 + 随机 IV，密文带 ENCv1: 前缀，兼容历史明文；密钥支持 32 位 hex/16B Base64/16 字符原文，来源如 MONITOR_CHANNEL_SECRET_KEY） |
| util/SecretMask | 识别前端回显掩码占位符（全 * 字符串），防止掩码被当真实值落库 |
| util/ServletRequestUtil | 请求解析工具；校验网关注入身份头 X-User-Id/X-Operator-Id + X-User-Ts/X-User-Sig（HMAC-SHA256(userId:ts, 内部令牌) + 时间窗）后才采信，resolveClientIp 按可信代理门控遍历 XFF，getRequestId 供审计串链 |
| util/Sm4Util | SM4 国密加解密（BouncyCastle）；sm-crypto 互通格式 hex(IV)+hex(密文)，requireMac=true 追加 HMAC-SM3 Encrypt-then-MAC（MAC 密钥由主密钥 SM3(key+"aidemo-sm4-mac") 派生，不新增密钥） |
| util/SqlLikeEscape | LIKE 模糊查询 %/_/\ 预转义，配套 Mapper ESCAPE \\，仅限模糊字段且不得叠加调用 |
| util/StringUtil | isEmpty/isNotEmpty/isBlank/isNotBlank 等轻量字符串判断 |
| util/ThrowableTextUtil | 异常消息截断与堆栈转字符串（堆栈 2000 字符封顶），日志埋点共用 |
| util/TimeZones | 统一业务时区常量 ZoneId CN=Asia/Shanghai，LocalDateTime.now() 必须显式传入 |
| util/TlsSupport | 终端设备链路 TLS；默认系统信任库严格校验，自签设备经 truststore 注入，仅 TERMINAL_TLS_INSECURE=true 显式回退信任所有并告警 |

### 2.13 测试（10 个）

InternalAuthFilterConfigTest、RestClientsTest、SqlLogDesensitizerTest、ResultTraceIdTest、IpCidrTest、JsonMapperFactoryTest、ServletRequestUtilTest、Sm4UtilMacTest、SqlLikeEscapeTest、ThrowableTextUtilTest（安全/边界行为均有测试锚点）。

## 3. 关键机制

### 3.1 统一响应（HTTP 恒 200 + body.code）

所有异常 HTTP 状态均为 200，前端以 body.code 判业务态（Result + GlobalExceptionHandler + CommonConstant）：

| code | 含义 | 产生处 |
| --- | --- | --- |
| 200 | 操作成功 | Result.success() |
| 400 | 参数校验/绑定失败、唯一键冲突、上传超限 | GlobalExceptionHandler 各专项 handler |
| 404 | 路由不存在/HTTP 方法不支持（NoResourceFound/NoHandlerFound/MethodNotSupported） | handleNotFound |
| 401/403 | 未授权/禁止访问（常量预留，实际由网关与各过滤器直出） | CommonConstant |
| 500 | 未知系统异常（返回固定文案「系统繁忙，请稍后重试」，e.getMessage() 不外泄） | handleException |
| 业务自定义 | BusinessException(code, message) 直出，message 为业务语义 | 各服务 throw |

异常返回结构：{code, message, data:null, traceId}。traceId 优先 MDC "traceId"（micrometer-tracing/Brave），回退请求头 X-Request-Id（截 64 字符），由 GlobalExceptionHandler 统一填充。未捕获异常同时发 RocketMQ operation-exception-log（含 messageId 幂等、operation 解析优先 @OperationLog.operation() → springdoc @Operation.summary() → Bean#方法名），并检查 OperationLogAspect 的 EXCEPTION_LOGGED 标记防重复。

### 3.2 traceId 贯通（MDC → X-Request-Id）

链路：网关 GlobalLogFilter 生成/透传 X-Request-Id → 下游 Servlet 服务将请求头写入 MDC("traceId")（micrometer-tracing/Brave 集成）→ 日志与 Result.traceId 统一携带 → GlobalExceptionHandler 填充时优先 MDC，缺失回退请求头 X-Request-Id（截 64 字符）。审计消息（@OperationLog 切面、访问审计）均带 requestId 串链。

### 3.3 分页双层钳制

| 层 | 类 | 规则 |
| --- | --- | --- |
| DTO 层 | BasePageQuery | pageNum 默认 1、pageSize 默认 10；setter 钳制：非法归默认、pageSize ≤ 200 |
| SQL 层 | PageBounds | MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000、默认 1/10；入 SQL 前统一归一化，防负 offset 与全表拉取 |

两层阈值并存：BasePageQuery 是 DTO 层防呆，PageBounds 是 SQL 拼接前最终防线，调用方一律先归一化再拼 LIMIT/OFFSET。返回统一 PageResult（total/pageNum/pageSize/totalPages/records）。注意 CommonConstant.MAX_PAGE_SIZE=100 与 PageBounds.MAX_PAGE_SIZE=500 数值不同，前者是旧常量，后者是等保整改后的实际钳制上限。

### 3.4 @OperationLog 切面（18 个使用类，RocketMQ 投递）

@OperationLog + OperationLogAspect 是 common 对外最核心的横切能力，rg 证据（main 源码，不含 test）标注方覆盖三个业务服务共 18 个类：

| 服务 | 使用类 |
| --- | --- |
| admin-api（13） | SysUserController、SysRoleController、SysRoleGroupController、SysPermissionController、SysMenuController、SysDepartmentController、SysDepartmentImportController、SysConfigController、SysMessageController、SysUserSkinPreferenceController、SysUserImportController、TotpController、DormantAccountTask（任务也审计） |
| admin-auth（1） | AuthController |
| admin-log（4） | LogController、AuditLogController、DeadLetterController、UserOperationLogServiceImpl（服务层亦标注） |

消费链路：切面发 RocketMQ 操作日志 → admin-log UserOperationLogConsumer 消费落库；GlobalExceptionHandler 兜底发 operation-exception-log。RocketMQTemplate 缺失（@Autowired(required=false)）时 debug 日志静默跳过，不阻断业务。

### 3.5 cluster Redis + MySQL 双层互斥

ClusterJobLock：Redis SETNX 只作前置快路径（弱一致），正确性由 MySQL sys_scheduler_job_slot 唯一索引（job + slot 时间桶）裁决；SchedulerSlotStore 遇 DuplicateKeyException 判他节点已执行，表异常自动降级不判重。

Redis key 约定（common 内 Redis 依赖为 optional，不向下游传递）：

| key 前缀 | 用途 |
| --- | --- |
| cluster:job:leader:{job} | runIfLeader 领导租约（弱一致，仅 Redis） |
| cluster:job:slot:{job} | 时间桶占用快路径标记（正确性以 MySQL 唯一索引为准） |
| cluster:job:running:{job} | 运行中重入锁（token 持有者续租/释放，Lua 脚本保证原子） |

租约 2~30 分钟；Redis 调用统一 500ms 超时 + 固定 2 线程池，超时/不可用一律降级数据库裁决，数据库也不可用时放行并 WARN（可用性优先）。装配条件：StringRedisTemplate 存在且 aidemo.cluster.job-lock.enabled=true（缺省开启），依赖缺件即降级。

### 3.6 SM4 加解密与密钥管理（只写存在性，不写密钥值）

| 机制 | 说明 |
| --- | --- |
| Sm4Util | SM4/CBC/PKCS5Padding + BouncyCastle，随机 IV；sm-crypto 互通格式 hex(IV)+hex(密文)；Encrypt-then-MAC 开关（requireSm4Mac）下报文追加 HMAC-SM3，MAC 密钥由主密钥 SM3(key+"aidemo-sm4-mac") 派生，不新增密钥 |
| SecurityProperties | 密钥仅来自环境变量 SM4_KEY；JWT 密钥仅来自 JWT_SECRET（≥32 字符，SHA-512 派生 HS512），均拒绝公开占位值；jwt.secret/sm4Key 无 setter，Nacos 中同名字段不会覆盖环境变量。网关上下行加密开关与白名单（sm4ResponseEncryption、sm4WhitelistPaths 等）也在该类 |
| SecretCrypto | 落库凭据加密：SM4/CBC + 随机 IV，密文带 ENCv1: 前缀，兼容历史明文；密钥支持 32 位 hex/16B Base64/16 字符原文，来源如 MONITOR_CHANNEL_SECRET_KEY |
| SecretMask | 识别全 * 掩码占位符，防止前端回显掩码被当真实值落库 |
| 内部令牌 | InternalAuthToken 单源（aidemo.internal-token / AIDEMO_INTERNAL_TOKEN），fail-closed；身份头配 HMAC-SHA256 签名 + 时间窗校验（ServletRequestUtil） |

### 3.7 auth filter fail-closed

InternalAuthFilterConfig（Servlet 服务通用）：校验 X-Internal-Token 定长一致（MessageDigest.isEqual）或命中 allow-path-prefixes（默认 /actuator,/error）放行，其余 403；默认 fail-closed，显式 enabled=false 仅本地调试并 WARN。网关侧 GatewayMarkerFilter 剥离入站伪造头后注入可信 X-Internal-Token 与 X-Gateway-Verified:1，下游凭此判定流量来源。

### 3.8 SQL 日志脱敏

mybatis.configuration.log-impl 指定 com.aidemo.common.logging.DesensitizedSqlLogImpl，SQL 与参数日志输出前经 SqlLogDesensitizer 掩码（password/secret/token/apikey/accesskey/authorization/privatekey 键名族包含匹配，Bearer/Basic、URL 参数、Map.toString 均覆盖，原子组防回溯）；warn/error 旁路同样脱敏。common 不提供 MyBatis 拦截器/字段自动填充/逻辑删除等 MetaObjectHandler；ID 生成走雪花（SnowflakeIdGenerator/IdUtil），非 MyBatis 内置。

## 4. 使用约定（新服务如何正确复用）

| 场景 | 约定 |
| --- | --- |
| 统一响应 | Controller 返回 Result.success(data)；业务错误 throw new BusinessException(code, message)，message 为可直出前端的业务语义文案；不自建异常体系，不自定义 HTTP 状态码（异常统一 HTTP 200 + body.code） |
| 异常兜底 | Servlet 服务自动装配 GlobalExceptionHandler；未捕获异常自动进 operation-exception-log 管道，无需手工上报 |
| 分页 | 入参继承 BasePageQuery；SQL 拼接前必须先经 PageBounds 归一化再拼 LIMIT/OFFSET；返回用 PageResult.of(...) 自动算总页数 |
| 加密 | 传输/存储 SM4 用 Sm4Util（开关与白名单由 SecurityProperties 统一管）；落库凭据加密用 SecretCrypto（密文带 ENCv1: 前缀，兼容历史明文）；前端回显掩码落库前用 SecretMask 识别拦截 |
| JWT | 签发/校验统一走 JwtService；密钥只经环境变量 JWT_SECRET 注入，不在配置文件写密钥值 |
| 审计 | 写操作方法/类标注 @OperationLog（module/operation 必填语义化）；RocketMQTemplate 缺失时切面静默跳过，不阻断业务 |
| 分布式定时任务 | 多实例互斥用 ClusterJobLock.runOnce / runIfLeader，不自写 SETNX 逻辑；MySQL 槽位表 sys_scheduler_job_slot 由 SchedulerSlotStore 托管 |
| 内部鉴权 | 服务间调用带 X-Internal-Token；读取网关注入身份头必须经 ServletRequestUtil（含 X-User-Sig 校验 + 时间窗），不得直接信任裸头 |
| ID 生成 | 全仓用 IdUtil.nextId()/nextIdStr()（雪花），不要用数据库自增做主键策略 |
| 时区 | LocalDateTime.now() 必须显式传 TimeZones.CN，禁止无参 now() |
| 出站 HTTP | 用 RestClients 构造 RestClient，显式正数连接/读超时，禁止 0/负数（0=永不超时） |
| SQL 日志 | log-impl 指定 DesensitizedSqlLogImpl；LIKE 模糊字段用 SqlLikeEscape 预转义且配套 ESCAPE \\，不得叠加调用 |
| JSON | HTTP 层序列化走 JacksonConfig（Long→String）；内部 JSON 用 JsonMapperFactory.create()（保持数值），不要混用 |

## 5. v1 → v2 迁移说明

逐文件内容级 diff（git diff --no-index v1/common/src v2/common/src）结论：src/main 与 src/test 全部 49 个 Java 文件内容完全一致，仅换行符差异；差异只在构建产物与父坐标：

| 维度 | v1 | v2 | 结论 |
| --- | --- | --- | --- |
| 源码内容 | C:\Users\Administrator\IdeaProjects4\ai-demo\common\src | src/main + src/test 逐文件一致（仅换行符差异） | 原样平移，无逻辑改动 |
| 构建产物 | v1 带 target/（class、jacoco 报告等） | v2 已全部剔除 | 仓库瘦身，无行为影响 |
| pom 坐标 | groupId=com / version=0.0.1-SNAPSHOT | groupId=ai.demo / version=1.0-SNAPSHOT，显式 relativePath 指向根 pom | 配合 v2 多模块化（ADV-13） |
| 字段填充/拦截器 | 无 MetaObjectHandler / MyBatis 拦截器 | 同样无 | 「无字段填充/拦截器」是事实现状，不是迁移缺失项 |
| 包名 | com.aidemo.common | com.aidemo.common | 未做 v2 化包重构，属后续演进候选 |

即 common 本身尚未做 v2 化改造，属于「原样平移」状态；Spring Boot 4/Jackson 版本语义等潜在适配点是后续 v2 演进的候选工作面（当前以可编译运行的实际状态为准）。

## 6. 技术指标

> 以下为设计指标与静态参数，未含压测实测数据；全部数值取自仓库代码常量与 2026-11-21 盘点（common 为基础库，无独立运行时指标，以机制参数与规模口径为主）。

| 指标 | 数值 | 出处 |
| --- | --- | --- |
| 模块规模 | main 39 个 Java 文件 + test 10 个（util 包 17 个工具类），全部分类清单一一致 | inventory/common.md、本文 §2 |
| 统一响应码表 | 200 成功 / 400 参数校验·唯一键冲突·上传超限 / 404 路由不存在·方法不支持 / 500 未知系统异常（固定文案「系统繁忙」）；401/403 常量预留（由网关与过滤器直出）；业务自定义经 BusinessException(code, message) 直出 | 本文 §3.1、common/.../constant/CommonConstant.java、exception/BusinessException.java |
| 异常响应结构 | {code, message, data:null, traceId}，HTTP 恒 200，前端以 body.code 判业务态 | 本文 §3.1 |
| 分页双层钳制 | DTO 层 BasePageQuery：pageNum 默认 1、pageSize 默认 10、上限 200；SQL 层 PageBounds：MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000、默认 1/10 | common/.../result/BasePageQuery.java:47、util/PageBounds.java:19-22 |
| 分页钳制口径 | CommonConstant.MAX_PAGE_SIZE=100 为旧常量，实际入 SQL 前钳制以 PageBounds（500）为准 | 本文 §3.3 |
| SM4 传输加密 | SM4/CBC/PKCS5Padding + BouncyCastle，随机 IV；报文 = hex(IV,32字符) + hex(密文) [+ hex(HMAC-SM3,64字符)]，Encrypt-then-MAC | common/.../util/Sm4Util.java:26-49 |
| SM4 完整性 | HMAC-SM3 EtM（RFC 2104 构造），MAC 密钥由主密钥 SM3(key+"aidemo-sm4-mac") 派生，不新增密钥；解密前先验 MAC，篡改即拒 | Sm4Util.java:49、251-264 |
| 落库凭据加密 | SecretCrypto：SM4/CBC + 随机 IV，密文带 ENCv1: 前缀，无前缀按历史明文兼容读取；密钥支持 32 位 hex / 16B Base64 / 16 字符原文 | common/.../util/SecretCrypto.java:23 |
| JWT 密钥派生 | 原始密钥 ≥32 字符，SHA-512 摘要派生 64 字节 HS512 HMAC 密钥；弱密钥直接拒绝启动 | common/.../util/JwtService.java:49-59 |
| traceId 贯通 | 网关 X-Request-Id → MDC("traceId")（micrometer-tracing/Brave）→ Result.traceId / 日志统一携带；缺失回退请求头并截 64 字符 | 本文 §3.2 |
| 雪花 ID 位分配 | 0 符号位 + 41 位时间戳（EPOCH=2024-01-01，可用 69 年）+ 5 位数据中心 + 5 位机器 + 12 位序列；时钟回退抛 IllegalStateException；worker/datacenter 各 0-31 | common/.../id/SnowflakeIdGenerator.java:24-34、19 |
| 密码强度基线 | PASSWORD_REGEX：≥8 位（≤128）且含大小写/数字/特殊字符，DTO @Pattern 同源复用 | common/.../util/PasswordValidator.java:16-17 |
| 内部鉴权 | X-Internal-Token 定长比较（MessageDigest.isEqual）或 allow-path-prefixes（默认 /actuator,/error）；fail-closed；身份头签名时间窗 ±300s | common/.../filter/InternalAuthFilterConfig.java、util/ServletRequestUtil.java:40 |
| 集群任务互斥 | Redis SETNX 前置快路径（租约 2~30 分钟）+ MySQL sys_scheduler_job_slot 唯一索引裁决；Redis 调用统一 500ms 超时降级 | common/.../cluster/ClusterJobLock.java、本文 §3.5 |
| 审计切面覆盖 | @OperationLog 三个业务服务共 18 个使用类（admin-api 13 / admin-auth 1 / admin-log 4），RocketMQ 异步投递，缺 template 静默跳过 | 本文 §3.4 |
| 出站 HTTP 规范 | RestClients 强制显式正数连接/读超时，拒绝 0/负数（0=永不超时） | common/.../http/RestClients.java |
| SQL 日志脱敏 | DesensitizedSqlLogImpl + SqlLogDesensitizer：password/secret/token/apikey/accesskey/authorization/privatekey 键名族包含匹配，Bearer/Basic、URL 参数、Map.toString 均覆盖，原子组防回溯 | common/.../logging/SqlLogDesensitizer.java |
| 异常消息截断 | ThrowableTextUtil：堆栈转字符串封顶 2000 字符 | common/.../util/ThrowableTextUtil.java |
| 测试锚点 | 10 个测试类（InternalAuthFilterConfigTest、Sm4UtilMacTest、ServletRequestUtilTest 等），安全/边界行为有测试锚点 | 本文 §2.13 |

## 7. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-21 | 初版（ADV-35，ADV-39 独立验收 PASS WITH NOTES） |
| v1.1 | 2026-11-21 | 新增「技术指标」章节（ADV-41 三分法重构） |

## 8. 事实源

- docs/agents/v1-admin-docs/inventory/common.md（2026-11-21 盘点，主事实源）
- docs/agents/v1-admin-docs/inventory/admin-auth.md、admin-gateway.md、admin-log.md（补充上下文：Servlet/WebFlux 装配约束、网关过滤器链、日志消费链）
- 仓库代码复核：common/src/main/java（39 文件，含 util 包 17 文件实数）、common/src/test/java（10 文件）、common/pom.xml、api/admin-api/pom.xml、api/admin-auth/pom.xml、api/admin-log/pom.xml、gateway/admin-gateway/pom.xml
