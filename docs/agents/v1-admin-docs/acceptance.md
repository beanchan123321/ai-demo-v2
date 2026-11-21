# ADV-39 独立验收报告：v1-admin-docs 六份文档对照代码复核

- 验收人：acceptance 独立单元（未参与 6 份草稿与 5 份盘点的实现）
- 验收日期：2026-11-21
- 验收方法：直接读取 api/admin-api、api/admin-auth、api/admin-log、gateway/admin-gateway、common 五个模块的实际源码逐项核对（非仅信盘点）；发现疑点回读代码定论后才记结论
- 写域：仅本文件（docs/agents/v1-admin-docs/acceptance.md），未做 git/Notion/Jira 操作

## 1. 结论

**PASS WITH NOTES**

六份文档的核心断言（端点路径/方法/权限、锁定与限速阈值、JWT 派生与轮换、MQ 主题与幂等、过滤器 order、白名单、HMAC 身份签名、分页钳制、@OperationLog 类数、util 数量、保留策略）经代码逐项核对全部成立。发现 3 处次要口径偏差（1 处数字笔误、2 处文档自复制产生的重复段），均不影响技术正确性，已列入不一致清单；另 Notion 页面抽查因当前会话无 Notion 工具未执行，如实记录。

## 2. 逐文档核查表

### 2.1 tech-admin-api.md（核查 15 项，一致 15）

| # | 核查项 | 代码位置 | 文档断言 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | 端口 8082 | api/admin-api/src/main/resources/application.yaml（server.port: 8082） | 8082 | 一致 |
| 2 | 启动类与注解 | UserApiApplication.java：扫描 com.aidemo.api.admin + com.aidemo.common，@EnableCaching/@EnableScheduling/@EnableDiscoveryClient/@MapperScan("com.aidemo.api.admin.mapper") | 同左 | 一致 |
| 3 | 包名 com.aidemo.api.admin | 目录树 + UserApiApplication | 仅 Maven groupId=ai.demo，Java 包非 ai.demo.v2.* | 一致 |
| 4 | BCrypt strength=10 | config/SecurityBeanConfig.java：new BCryptPasswordEncoder(10) | strength=10 | 一致 |
| 5 | POST /api/admin/user/login 免登录 | SysUserController.java @PostMapping("/login")；路径在网关白名单 | 验证码→BCrypt→锁定→IP 限速→TOTP preAuthToken | 一致 |
| 6 | POST /api/admin/user/login/totp | SysUserController @PostMapping("/login/totp")，consumePreAuthToken+verifyCode | preAuthToken+动态码换正式 Token | 一致 |
| 7 | POST /api/admin/user/detail + user:view + 脱敏 | SysUserController.getById：requireButtonPermission("user:view")，非本人且非超管 maskPhone/maskEmail | 需登录 + user:view；非本人非超管脱敏 | 一致 |
| 8 | POST /api/admin/user（新增）密码复杂度 + 绑定时 step-up | save()：PasswordValidator.validate；roleIds/groupIds 非空时 requireStepUpTotp；服务内无按钮码（网关 api_path 授权） | 需登录 + user:add | 一致（权限来源为网关 api_path，文档口径正确） |
| 9 | POST /api/admin/user/delete + step-up + 吊销会话 | delete()：requireButtonPermission("user:delete") + requireStepUpTotp + evictPermissionCache + invalidateUserRefreshTokens | 同左 | 一致 |
| 10 | POST /api/admin/user/reset-password：系统生成、明文一次、超管保护 + step-up | resetPassword()：resetPasswordWithGenerated + protectSuperAdmin + requireStepUpTotp + 吊销会话 | 同左 | 一致 |
| 11 | POST /api/admin/user/status：禁用清快照 + 吊销 Refresh | updateStatus()：status=0 时 evict + invalidate | 同左 | 一致 |
| 12 | POST /api/admin/user/vo 遗留端点 user:edit | getVoById()：@PostMapping("/vo") + requireButtonPermission("user:edit")，注释确认无调用方 | 同左 | 一致 |
| 13 | 锁定 5 次/30 分钟 | SysUserServiceImpl：MAX_LOGIN_FAIL_COUNT=5、LOCK_DURATION_MINUTES=30，Lua INCR+TTL 原子 | 同左 | 一致 |
| 14 | IP 限速 15 分钟 20 次、用户不存在也计数 | MAX_LOGIN_FAIL_PER_IP=20、IP_FAIL_WINDOW_MINUTES=15；login() 中 user==null 分支 incrementIpFailCount | 同左 | 一致 |
| 15 | 密码历史防撞最近 5 条、90 天 mustChangePwd | SysUserServiceImpl PASSWORD_HISTORY_SIZE=5；TokenService.mustChangePassword：pwdResetTime 超 securityProperties.passwordMaxAgeDays（默认 90，SecurityProperties） | 同左 | 一致 |

### 2.2 tech-admin-auth.md（核查 12 项，一致 12）

| # | 核查项 | 代码位置 | 文档断言 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | 端口 8084 | api/admin-auth/src/main/resources/application.yaml | 8084 | 一致 |
| 2 | 3 个端点 | AuthController：POST /api/auth/check、POST /api/auth/refresh、GET /api/auth/health | 同左 | 一致 |
| 3 | /check 仅取 Authorization 头、path 缺失 fail-closed 403 | check()：仅 authHeader；path 空 → 403「鉴权请求缺少目标路径」 | 同左 | 一致 |
| 4 | /refresh 轮换：旧 token 消费、新 token 入索引 | AuthService.refreshToken：先读后换、set 新 refresh + add 索引 + expire 8d + delete 旧 + remove 索引 | 同左 | 一致 |
| 5 | JWT HS512 + SHA-512 派生 64 字节 | common JwtService.buildSigningKey：MessageDigest SHA-512 → Keys.hmacShaKeyFor（64 字节）；<32 字符拒绝启动 | 同左 | 一致 |
| 6 | validateToken 五步顺序 | AuthService.validateToken：黑名单→签名→快照（缺失 401 fail-closed）→空闲超时（超时拉黑 TTL=剩余有效期）→续期 | 同左 | 一致 |
| 7 | 授权判定顺序：mustChangePwd→permit→自助→apiPaths→菜单兜底 | checkPermission：顺序与文档①-⑤完全一致；mustChangePwd 仅放行 logout/menu/current/user/password | 同左 | 一致 |
| 8 | 菜单兜底默认关闭 | @Value("${auth.menu-fallback-enabled:false}") | 默认 false | 一致 |
| 9 | fail-open #1 黑名单 Redis 故障放行 | isTokenBlacklisted catch → return false，注释显式声明 fail-open 取舍 | 同左 | 一致 |
| 10 | fail-open #2 TrustedClientIpResolver 默认 RFC1918 | TrustedClientIpResolver.java:36-38 注释「fail-open」+启动 WARN | 同左 | 一致 |
| 11 | fail-open #3 401 审计限流 SETNX 失败放行 | AuthController.shouldSend401Audit catch → return true | 同左 | 一致 |
| 12 | 401 审计限速 ip+path 每分钟 1 条、key 截断 120 | shouldSend401Audit：auth:401audit:{ip}:{safePath}，setIfAbsent 1min，path 截 120 + 去换行 | 同左 | 一致 |

### 2.3 tech-admin-log.md（核查 14 项，一致 13，笔误 1）

| # | 核查项 | 代码位置 | 文档断言 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | 端口 8085 | api/admin-log/src/main/resources/application.yaml | 8085 | 一致 |
| 2 | LogController 7 端点 | @GetMapping /operation/page、@PostMapping /operation/detail、GET /operation/export、GET /exception/page、POST /exception/detail、GET /access/page、POST /access/detail | 7 个 | 一致（见 #10 汇总数口径） |
| 3 | DeadLetterController 1 端点 | @PostMapping /dead-letter/replay + replayPermissionGuard.requireReplayAllowed | 同左 | 一致 |
| 4 | AuditLogController 2 端点 | GET /audit-logs、GET /audit-logs/verify | 同左 | 一致 |
| 5 | 3 个 MQ topic | LogTopics：user-operation-log、operation-exception-log、access-audit-log | 同左 | 一致 |
| 6 | maxReconsumeTimes=3、批拉取 50 | @RocketMQMessageListener(maxReconsumeTimes=3)；CONSUME_BATCH_SIZE=50 | 同左 | 一致 |
| 7 | messageId 幂等 | 消费端批内去重 + UserOperationLogMapper.xml「ON DUPLICATE KEY UPDATE id=id」（uk_message_id） | 同左 | 一致 |
| 8 | 导出上限 10000、keyset 每批 500 | UserOperationLogServiceImpl：EXPORT_MAX_ROWS=10000、EXPORT_BATCH_SIZE=500 | 同左 | 一致 |
| 9 | 保留 200 天、每日 03:30、批 2000、单表 50 万 | LogRetentionTask：@Value("${log.retention-days:200}")、cron 0 30 3、BATCH_SIZE=2000、MAX_DELETE_PER_RUN=500_000；哈希链/死信表不清理 | 同左 | 一致 |
| 10 | 端点总数 11 | 分控制器实数 7+1+2=10；文档 §3 标题「11 个端点」与其自身分节明细相加不符 | 11 | 不一致（数字笔误，明细 7+1+2 正确） |
| 11 | 死信重放默认 500 上限 1000、3 组固定映射 | DeadLetterLogServiceImpl：REPLAY_DEFAULT_LIMIT=500、REPLAY_MAX_LIMIT=1000、GROUP_TO_TOPIC 3 组 | 同左 | 一致 |
| 12 | audit-logs 本地钳制 pageNum≥1、pageSize 1–200 | AuditLogServiceImpl：pageSize null/<1 → 20，Math.min(pageSize, 200) | 同左 | 一致 |
| 13 | page/detail 不加 @OperationLog、export 例外 | LogController/AuditLogController 注释 + 代码（page/detail 无注解；export 有） | 同左 | 一致 |
| 14 | verify 失败 code=500 + 断链定位 | AuditLogController.verify：Result.error(500, "...校验失败: " + message) | 同左 | 一致 |

### 2.4 tech-admin-gateway.md（核查 13 项，一致 12，重复段 1）

| # | 核查项 | 代码位置 | 文档断言 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | 端口 8080、7 条路由、lb://、仅 Path 断言 | application.yaml（gateway.routes）：admin-api/admin-auth/admin-log/monitor-service/data-bi/data-warehouse/terminal-monitoring | 同左 | 一致 |
| 2 | 过滤器 order：Marker/Sm4Decrypt=HP，Method=+1，Security=+2，Auth=+3，Log=+4，Sm4Resp=+4，Download=-200 | 各过滤器 getOrder() 现读：HIGHEST_PRECEDENCE、HP、HP+1、HP+2、HP+3、HP+4、HP+4、-200 | 同左 | 一致 |
| 3 | 异常处理器 @Order(-2) | GatewayExceptionHandler（@Order(-2)，Result 形状 JSON） | 同左 | 一致 |
| 4 | 白名单 6 条 | AuthProperties：login、logout、captcha、/api/auth/health、/api/auth/refresh、/favicon.ico；/check 不在 | 同左 | 一致 |
| 5 | 剥离 6 身份头 | AuthFilter：remove X-Operator-Id/X-User-Id/X-User-Sig/X-User-Ts/X-Operator-Name/X-Username（所有请求含白名单） | 同左 | 一致 |
| 6 | 鉴权转发 /check + 3s/5s 超时 + 兜底直连 | AuthFilter：lb://admin-auth/api/auth/check，connect 3000ms/responseTimeout 5s；lb 失败兜底 authServiceUrl；超时不兜底 | 同左 | 一致 |
| 7 | fail-closed 契约：缺 code/缺 userId 一律 401；503 特判透传 | AuthFilter：缺 code 401（旧 fail-open 已修注释）、code=200 缺 userId 401、503 透传 | 同左 | 一致 |
| 8 | X-User-Sig = HMAC-SHA256(userId+":"+ts, internalToken) 十六进制小写 | AuthFilter.signIdentity：HmacSHA256，HexFormat 小写 | 同左 | 一致 |
| 9 | GatewayMarkerFilter 剥离入站标记头再注入 | GatewayMarkerFilter：remove MARKER/TOKEN 后 set；internalToken 空则不注入 | 同左 | 一致 |
| 10 | CORS 兜底仅 127.0.0.1:3000 与 localhost:3000、exposedHeaders 含 X-Encrypt-Type | application.yaml globalcors | 同左 | 一致 |
| 11 | 限流就绪未挂载 | RateLimiterConfig 存在；application.yaml 路由无 RequestRateLimiter | 同左 | 一致 |
| 12 | SM4 白名单默认豁免 logout/refresh/health/check/favicon、登录不豁免 | SecurityProperties.sm4WhitelistPaths 默认值 5 条（不含 login） | 同左 | 一致 |
| 13 | §2 路由表末行 / §3 限流段 / §4.5 CORS 段重复 | 文档同一段内容连续出现两次 | 单次出现 | 不一致（编辑残留，内容本身正确） |

### 2.5 tech-common.md（核查 12 项，一致 12）

| # | 核查项 | 代码位置 | 文档断言 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | main 39 / test 10 | 目录实数：common/src/main/java 39 个 .java，src/test/java 10 个 | 同左 | 一致 |
| 2 | util 17 个 | common/util 17 个 .java（名单与文档逐一对应） | 17 | 一致 |
| 3 | 响应码 200/400/404/401/403/500 + HTTP 恒 200 | Result.success code=200；GlobalExceptionHandler：校验/唯一键/超限 400，NotFound 404，兜底 500「系统繁忙，请稍后重试」，全部 HttpStatus.OK；BusinessException 直出 | 同左 | 一致 |
| 4 | 分页双层钳制 200/500 | BasePageQuery.setPageSize ≤200；PageBounds.MAX_PAGE_SIZE=500、MAX_PAGE_NUM=100000 | 200/500 | 一致 |
| 5 | CommonConstant.MAX_PAGE_SIZE=100 与 500 并存说明 | CommonConstant.MAX_PAGE_SIZE=100 | 同左 | 一致 |
| 6 | @OperationLog 使用类 18 个 | 实数 18（admin-api 13 + admin-auth 1 + admin-log 4；common 的 Aspect/ExceptionHandler 是消费方不算标注方） | 18 | 一致 |
| 7 | traceId MDC 优先、回退 X-Request-Id 截 64 | Result.traceId 注释 + GlobalExceptionHandler.withTraceId | 同左 | 一致 |
| 8 | JwtService SHA-512 派生 HS512、<32 拒绝 | JwtService.buildSigningKey | 同左 | 一致 |
| 9 | ClusterJobLock Redis 快路径 + MySQL 唯一索引裁决 | cluster/ClusterJobLock、SchedulerSlotStore | 同左 | 一致 |
| 10 | InternalAuthFilterConfig fail-closed、allow-path-prefixes 默认 /actuator,/error | common/filter/InternalAuthFilterConfig | 同左 | 一致 |
| 11 | GlobalExceptionHandler @ConditionalOnClass(Servlet)、未捕获异常发 operation-exception-log | 类注解 + handleException sendExceptionLogToMQ | 同左 | 一致 |
| 12 | SM4/CBC 随机 IV、ENCv1: 前缀、掩码占位符 | Sm4Util、SecretCrypto、SecretMask | 同左 | 一致 |

### 2.6 product-requirements.md（抽查 6 项，一致 6）

| # | 抽查用户故事/断言 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| 1 | US-01：5 次锁 30 分钟；IP 15 分钟 20 次（含用户名不存在） | SysUserServiceImpl 常量与 login()/checkIpFailLimit() 行为 | 一致 |
| 2 | US-03：mustChangePwd 仅放行 logout/menu/current/user/password；超 90 天触发；防撞最近 5 条历史 | AuthService.mustChangePwdAllowed 三路径白名单；TokenService.mustChangePassword 90 天；PASSWORD_HISTORY_SIZE=5 | 一致 |
| 3 | US-04：重置密码系统生成、明文一次、超管保护、step-up（未绑定放行并告警） | SysUserController.resetPassword + protectSuperAdmin + StepUpTotpGuard 语义 | 一致 |
| 4 | US-11：导出命中 12000 条时按 10000 上限截断/拒绝；列结构不含 TEXT 大字段 | EXPORT_MAX_ROWS=10000（截断实现，文档已注明「按实际实现」）；toExportRow 列结构 | 一致 |
| 5 | US-13：死信重放默认 500 上限 1000、log:deadletter:replay 或 admin 白名单 fail-closed | DeadLetterLogServiceImpl 常量 + DeadLetterReplayPermissionGuard | 一致 |
| 6 | §3.8 保留 200 天/03:30/批 2000/50 万、审计链 pageSize 1–200；§6.1 三处 fail-open 描述 | LogRetentionTask、AuditLogServiceImpl、AuthController/TrustedClientIpResolver | 一致 |

## 3. 不一致清单

| # | 文档 | 位置 | 问题 | 代码证据与定论 | 严重度 |
| --- | --- | --- | --- | --- | --- |
| 1 | tech-admin-log.md | §3 标题「接口清单（全部 11 个端点）」 | 端点总数写 11，实际 7+1+2=10；文档 §3 自身分节明细与 product-requirements.md「admin-log 10 个端点（3 Controller）」均为 10 | LogController（7）+ DeadLetterController（1）+ AuditLogController（2） | 低（数字笔误，不影响明细正确性） |
| 2 | tech-admin-gateway.md | §2 路由表末行、§3 限流段、§4.5 标题 | 同一段内容连续重复出现两次（疑似编辑残留） | — | 低（内容正确，建议清理） |
| 3 | tech-admin-log.md | §4.5 表内「应用日志」行 | 「应用日志」行重复出现两次 | — | 低（同上） |

未发现路径/方法/权限/阈值/机制类的实质性错误。

## 4. Notion 页面抽查结论

任务建议用 notion_fetch 抽 1-2 页比对。当前会话未配置 Notion MCP 工具（可用工具清单中无 notion_* 可调用项），无法在不越权引入外部工具的情况下完成远端比对。本项记 **未执行（工具缺失）**，不影响本地代码口径验收结论；建议主控在有 Notion 工具的会话补一次发布内容与 drafts 的一致性抽查。

## 5. 覆盖与限制

- 本轮为静态代码复核（文件读取），未启动服务、未运行 Maven/测试/浏览器，符合验收手册「无业务实现改动不运行业务命令」边界。
- Nacos 远端配置（路由表运行时值、permit-paths 覆盖值、retention 参数生效值）不进仓库，文档已如实标注「待运行时核实」，本轮按仓库兜底口径验收。
- 密钥类断言仅验证存在性与机制（无 setter、环境变量注入、非占位值校验），未读取任何密钥值。