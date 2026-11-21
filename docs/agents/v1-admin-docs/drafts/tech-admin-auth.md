# admin-auth 技术开发文档

> 版本：v1.0 · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先；已通过独立验收（PASS WITH NOTES，2026-11-21）。
> 事实源：docs/agents/v1-admin-docs/inventory/admin-auth.md（盘点 2026-11-21）+ 仓库代码复核（AuthController / AuthService / application.yaml 现读）。
## 1. 模块概述

admin-auth 是认证与权限验证服务（spring.application.name=admin-auth），充当网关的鉴权后端：验证 JWT Access Token、按用户校验路径权限、管理 Refresh Token 轮换与 Token 黑名单。明确不做登录、不发验证码、不直接查 MySQL（登录/验证码/防爆破在 admin-api，本文仅注明归属）。

| 项 | 值 | 说明 |
| --- | --- | --- |
| 启动类 | com.aidemo.api.auth.AuthApplication | 扫描 com.aidemo.api.auth + com.aidemo.common，@EnableDiscoveryClient |
| 端口 | 8084 | application.yaml / bootstrap.yaml 一致兜底；Nacos admin-auth.yaml 可覆盖 |
| 上下文路径 | 无 server.servlet.context-path | 接口前缀 /api/auth，经网关路由 Path=/api/auth/** |
| 数据库 | 无（不连 MySQL） | pom 显式排除 common 传递的 mybatis-spring-boot-starter 与 spring-boot-starter-jdbc；application.yaml 再排除 DataSourceAutoConfiguration / MybatisPlusAutoConfiguration，双重保险 |
| 依赖中间件 | Redis、Nacos、RocketMQ | Redis 承担权限快照/Refresh Token/黑名单/401 审计限速/会话活跃键；Nacos 配置+注册；RocketMQ 只作鉴权失败审计生产方 |
| 可观测 | Actuator + Micrometer Prometheus（/actuator/prometheus）、Zipkin/Brave | — |
| 代码规模 | main 10 个 Java 文件 + 资源 3 + 测试 4 | AuthServiceTest、TrustedClientIpResolverTest 单测；AuthIntegrationTest 为 Testcontainers+Redis 全链路（无 Docker 自动跳过） |
| v1 → v2 | src 全部 13 个文件逐文件 diff 零差异 | v2 为 v1 整体平移（多模块化迁移），pom 仅 Maven 坐标变化 |

架构位置：客户端 → njet（注入 X-Real-IP）→ admin-gateway:8080 →（服务间调用）admin-auth:8084。/api/auth/check 是网关每请求调用的内部接口（网关经服务发现直连，不经对外路由）；/api/auth/refresh、/api/auth/health 经网关白名单对外提供。
## 2. 架构与依赖

### 2.1 与 admin-gateway 协作

| 协作点 | 机制 |
| --- | --- |
| 鉴权调用 | 网关 AuthFilter（order HIGHEST_PRECEDENCE+3）对非白名单请求 POST lb://admin-auth/api/auth/check，body 带 {path, method}，请求头带原始 Authorization、X-Internal-Token、X-Gateway-Verified: 1、X-Real-IP、X-Request-Id；lb 解析失败兜底直连 authServiceUrl（默认 http://localhost:8084），连接 3s/响应 5s 超时，超时不兜底直接 503 |
| 内部鉴权 | admin-auth 侧 InternalAuthFilter（order 1，common 装配）校验 X-Internal-Token（与 aidemo.internal-token 定长比较，MessageDigest.isEqual）或命中 allow-path-prefixes（默认 /actuator,/error）；IdentityHeaderGuardFilter（order 0）拦截伪造身份头；未配置令牌且未显式关闭时全部拒绝（fail-closed） |
| 客户端 IP | TrustedClientIpResolver（N16）：仅当 TCP 直连对端 ∈ aidemo.security.client-ip.trusted-proxies（默认 loopback + RFC1918，fail-open，启动 WARN 提示生产显式收敛）时采信网关透传的 X-Real-IP，否则回退 remoteAddr；IPv4 CIDR 位运算匹配，IPv6 仅精确匹配 |
| 身份下发 | /check 通过后由网关回写 X-Operator-Id / X-User-Id / X-Operator-Name / X-Username + X-User-Ts（秒级时间戳）+ X-User-Sig（HMAC-SHA256(userId:ts, internalToken) 十六进制小写）；下游 Servlet 服务凭 common ServletRequestUtil.identityHeadersTrusted 验签采信 |
| 响应加密联动 | SecurityProperties.sm4WhitelistPaths 含 /api/auth/refresh、/api/auth/health、/api/auth/check、/api/admin/user/logout；登录/注册不豁免（必须 SM4 加密）。SM4 上下行加解密在网关完成，admin-auth 收到的已是明文 |
| 其他消费方 | admin-log 消费本模块发出的 access-audit-log Topic 落库；admin-api 登录签发 JWT/Refresh Token/权限快照（写入侧契约对齐：auth:refresh: 前缀 / auth:refresh-ids: 索引前缀 / 7d TTL），禁用/删除/重置密码时调 invalidateUserRefreshTokens / evictPermissionCache，权限变更调 refreshPermissionCache（重建而非删快照，防改权限误伤会话） |

### 2.2 与登录链路的分工（归属 admin-api，仅供理解 /check 上下文）

| 环节 | 位置 | 要点 |
| --- | --- | --- |
| 登录 | admin-api SysUserController.login / SysUserService | BCrypt(strength=10) 验密；图形验证码 GET /api/admin/user/captcha（网关白名单，Redis captcha:login:{key} TTL 120s 一次性）；账号 5 次失败锁 30 分钟（login:fail:{username}，Lua 原子 INCR+TTL）；IP 15 分钟 20 次（login:fail:ip:{sha256(ip)}，用户不存在类失败也计入） |
| 新账号/重置密码/超 90 天未改密 | admin-api | 权限快照内 mustChangePwd=true，由本模块前置拦截 |
| 登出 | admin-api POST /api/admin/user/logout（网关白名单） | Access Token 按 TTL=剩余有效期写入 token:blacklist:{jwt}；注销 refreshToken（body 提供则精确注销）、按 auth:refresh-ids:{userId} 索引吊销全部 Refresh Token、清除 auth:permissions:{userId}；本模块 isTokenBlacklisted 负责在 /check 时拒绝黑名单 Token |
| 菜单/权限点源数据 | admin-api（MySQL sys_menu / sys_permission，经角色关联） | 本模块只读权限快照；前端菜单由 admin-api /api/admin/menu/current 提供，本模块不下发菜单树 |

## 3. 接口清单（全部端点）

统一响应包装 Result{code,message,data}（common 模块）。除 /health 外均为 POST、application/json。/check 不加 @OperationLog（高频内部接口），失败走 access-audit-log 审计。

| HTTP 方法 | 完整路径 | 功能 | 权限 | 关键字段与备注 |
| --- | --- | --- | --- | --- |
| POST | /api/auth/check | 网关每请求调用：验证 token + 路径权限检查 | 网关专用内部接口（携带 X-Internal-Token + X-Gateway-Verified 经内部鉴权；经服务发现直连，不经对外路由） | Header Authorization: Bearer <JWT>（token 只从该头取，不接受 body 传 token）；body 可选 {path(≤500), method(≤16,大写)}。成功 code=200：data{userId, username, permCodes[]}；401「未登录或token已过期」/「token无效或已过期」；403「权限不足」附 data{userId,username}；403「鉴权请求缺少目标路径」（path 缺失 fail-closed）。不在网关白名单（开放会被匿名调用刷 RocketMQ 审计，网关 AuthProperties 注释原文） |
| POST | /api/auth/refresh | Refresh Token 换新 Access Token（等保 2.0） | 网关白名单放行；@OperationLog(module=认证, operation=刷新登录令牌) | body {refreshToken(≤64,必填)}。成功 data{token(新 Access), refreshToken(新,轮换), userId, username, permCodes[], apiPaths[]}；401「Refresh Token 无效或已过期，请重新登录」。每次刷新轮换：旧 Refresh Token 立即作废 |
| GET | /api/auth/health | 健康检查 | 网关白名单放行 | data="Auth service is running" |

无登出端点：登出在 admin-api POST /api/admin/user/logout（网关白名单内），见 §2.2。
## 4. 核心机制与流程

### 4.1 JWT HS512 派生

| 项 | 事实 |
| --- | --- |
| 密钥来源 | 环境变量 JWT_SECRET（至少 32 字符）；SecurityProperties 刻意不提供 setter，防 Nacos 占位密钥覆盖环境变量；绑定后校验非空且非公开占位值 |
| 派生算法 | common JwtService 用 SHA-512 将原始密钥派生为 64 字节 HMAC-SHA512 签名密钥 |
| claims | userId、username；subject=userId |
| 有效期 | 测试配置 aidemo.security.jwt.expiration-ms=14400000（4h）；SecurityProperties 代码默认 86400000ms（24h）。Access Token 本身不续期，靠 Refresh 轮换 |
| 校验方式 | JWT 签名离线验证（不依赖 Redis）；黑名单/权限/空闲超时查 Redis |

### 4.2 validateToken 五步（AuthService）

| 步骤 | 动作 | 失败处理 |
| --- | --- | --- |
| ① 黑名单检查 | token:blacklist:{jwt} 存在即拒 | Redis 故障 fail-open（代码注释显式声明取舍：已注销 Token 存活至自然过期，ERROR 接入告警流），见 §4.6 |
| ② JWT 签名验证 | JwtService.validateToken | 无效 → null |
| ③ 读权限快照 | auth:permissions:{userId} | 缺失/损坏/Redis 异常 → null → 401 要求重登，不以空权限放行（fail-closed） |
| ④ 会话空闲超时 | auth.idle-timeout-minutes 默认 30（0=关闭）；auth:last-active:{userId} Lua 原子 GET-比较-SET 滑动续期 | 超时则把当前 Token 按剩余 TTL 拉黑（防「删键后重试当首次活跃」绕过），要求重登 |
| ⑤ 活跃会话续期 | 先校验后续期，把权限快照 TTL 续至 7 天 | 防已超时 Token 续命 |

### 4.3 Refresh Token 轮换（POST /refresh）

| 步骤 | 动作 |
| --- | --- |
| 读旧 token | 不先删旧 refreshToken（全部成功后才消费，避免双 token 全失） |
| 解析 userId | 兼容 Number/String（admin-api 全局 Long→String 序列化） |
| 签发新 Access Token + 读权限快照 | 快照缺失则消费旧 token 并 401 要求重登 |
| 轮换落库 | 写新 auth:refresh:{uuid}（TTL 7d）；加入 auth:refresh-ids:{userId} 索引（TTL 8d）；删旧 token 键；从索引摘除旧值 |
| 收尾 | 重置 auth:last-active；续期权限快照 TTL。并发重放由 DEL（getAndDelete 语义）保证，仅首个到达的请求继续（代码注释） |

### 4.4 权限快照与滑动续期

- 快照由 admin-api 登录时写入 auth:permissions:{userId}（JSON：{menuPaths[], permCodes[], apiPaths[], mustChangePwd}，TTL 7d，活跃滑动续期至 7 天）。快照解析兼容旧版纯菜单列表格式。
- /check 成功响应下发 userId/username/permCodes[]；/refresh 额外下发 apiPaths[]。
### 4.5 路径授权判定顺序（默认拒绝）

| 顺序 | 判定 | 事实 |
| --- | --- | --- |
| ① mustChangePwd 拦截 | 完成改密前仅放行 /api/admin/user/logout、/api/admin/menu/current、/api/admin/user/password | 其余 403 并计入越权审计；后端强制拦截点，前端路由守卫可被绕过 |
| ② permit 放行清单 | auth.permit-paths（Nacos 可覆盖，逗号分隔，前缀匹配，改后重启 admin-auth 生效） | 默认：BI 面板 my-published/published/home、menu/current、message 前缀、user/guide/ 前缀、dept tree/list、role list、role-group list、monitor alert-event unread/read |
| ③ 登录用户自助接口 | menu/current、user/password、user/profile 及 /profile/ 前缀 | 按登录身份过滤，不构成越权 |
| ④ apiPaths 主鉴权 | 支持 METHOD:/path 方法限定 + Ant 通配符 **/?/{}；无方法前缀时精确或「pattern+/」前缀匹配 | 防 /api/user-group 被 /api/user 误匹配 |
| ⑤ 菜单兜底 | auth.menu-fallback-enabled 默认关闭（false） | 等保 2.0 B2-A4 默认拒绝；命中仅 WARN 提示 api_path 缺口；迁移期可临时打开 |

### 4.6 鉴权失败审计与 fail-open 声明

- /check 的 401（未登录/无效/空闲超时）与 403（越权/缺 path）发 access-audit-log Topic（async + SendCallback；rocketMQTemplate 为 @Nullable，MQ 不可用不影响鉴权）。消息字段：messageId（UUID，消费端幂等）、logType=AUTH_FAILURE、userId/username、accessUri、httpMethod、ip、userAgent、requiredPerm（失败原因）、statusCode（401/403）、success=false、requestId（X-Request-Id 透传）。
- 401 审计限速：同 ip+path 每分钟至多 1 条（auth:401audit:{ip}:{safePath} SETNX 1min；path 截断 120 字符 + 去换行控制符防 key 膨胀/注入）。
- 3 处 fail-open（代码注释显式声明）：

| # | 场景 | 声明的取舍 |
| --- | --- | --- |
| 1 | Token 黑名单校验遇 Redis 故障放行 | 可用性优先；已注销 Token 存活至自然过期（TTL=剩余有效期限窗），ERROR 接入告警流 |
| 2 | TrustedClientIpResolver 默认可信列表含全部 RFC1918 | fail-open；生产需 Nacos 显式收敛 trusted-proxies，启动打 WARN |
| 3 | 401 审计限流（SETNX）失败放行 | 保证审计消息不丢 |

### 4.7 Redis key 设计（本模块 6 类 + 关联登录侧 key）

| Key | 类型 | TTL | 写入方 | 用途 |
| --- | --- | --- | --- | --- |
| auth:permissions:{userId} | String(JSON: menuPaths/permCodes/apiPaths/mustChangePwd) | 7d，活跃滑动续期 | admin-api TokenService | 权限快照；缺失=会话失效 401 |
| auth:refresh:{uuid} | String(JSON: userId/username) | 7d | admin-api 创建 / admin-auth 轮换 | Refresh Token 本体 |
| auth:refresh-ids:{userId} | SET | 8d（TTL=7d+1d） | 两端契约一致 | 按用户吊销索引 |
| token:blacklist:{jwt} | String("idle-timeout"/"1") | Access Token 剩余有效期 | admin-api（登出）/ admin-auth（空闲超时拉黑） | 已注销/超时 Token 立即失效 |
| auth:last-active:{userId} | String(ms 时间戳) | idle+1 分钟 | admin-auth（Lua 原子 GET-比较-SET） | 会话空闲超时判定 |
| auth:401audit:{ip}:{safePath} | String("1") | 1min | admin-auth（SETNX） | 401 审计限速 |

关联 key（登录侧，admin-api 写入）：captcha:login:{key}（120s）、login:fail:{username}（30min 锁定窗口）、login:fail:ip:{sha256(ip)}（15min 窗口 20 次）、session:reg:{userId}（ZSet，SEC-014 并发会话上限，默认 0=不限制）、profile:edit:{userId}（5min）。

数据表：无。权限源数据在 admin-api 侧 sys_menu / sys_permission / sys_user / sys_user_role 等（不属于本模块）。
## 5. 配置与部署要点

| 项 | 说明 |
| --- | --- |
| 配置中心 | spring.config.import：optional:nacos:admin-auth.yaml + optional:nacos:nacos-common.yaml（Nacos 不可用时以本仓库 application.yaml 兜底启动） |
| Nacos 可覆盖项 | server.port、rocketmq.name-server、auth.permit-paths（逗号分隔，前缀匹配，改后需重启 admin-auth）、auth.idle-timeout-minutes（默认 30，0=关闭）、auth.menu-fallback-enabled（默认 false）、aidemo.security.client-ip.trusted-proxies、aidemo.security.jwt.expiration-ms、aidemo.internal-auth.* |
| 环境变量 | JWT_SECRET（≥32 字符，必须注入，SecurityProperties 无 setter 不接受 Nacos 占位值）、AIDEMO_INTERNAL_TOKEN / aidemo.internal-token（服务间令牌，未配置且未关闭内部鉴权时全部拒绝）、AIDEMO_SM4_KEY（网关侧，本模块只收明文）。本文档不记录任何密钥值 |
| 可观测性 | logback 双通道：普通日志 neverBlock=true 可丢；ERROR 通道 neverBlock=false 不丢（保审计证据）；日志含 traceId |
| 部署形态 | v2 多模块微服务，api 聚合 POM 构建，spring-boot-maven-plugin 模块级启用，package 产出可直接 java -jar 的可执行 jar |

## 6. 技术指标

> 以下为设计指标与静态参数，未含压测实测数据；全部数值取自仓库代码常量/配置兜底值与 2026-11-21 盘点，Nacos 运行时可覆盖项以实际配置为准。

| 指标 | 数值 | 出处 |
| --- | --- | --- |
| 服务端口 | 8084（application.yaml / bootstrap.yaml 一致兜底） | api/admin-auth/src/main/resources/application.yaml |
| 端点规模 | 3 个端点（/check、/refresh、/health，除 health 外均 POST） | 本文 §3 接口清单 |
| /check 性能设计 | 网关侧 WebClient 连接超时 3s / 响应超时 5s，超时不兜底直接 503；校验为 JWT 离线验签 + Redis 查询，无数据库依赖 | gateway/.../filter/AuthFilter.java:93-95（CONNECT_TIMEOUT_MILLIS=3000 / responseTimeout 5s） |
| /check 请求体约束 | path ≤500 字符、method ≤16 字符（强制大写），缺失 fail-closed 403 | api/admin-auth/.../controller/AuthController.java（body 校验） |
| JWT 算法 | HS512（JJWT），claims 含 userId/username，subject=userId | common/.../util/JwtService.java |
| JWT 密钥派生 | 原始密钥 ≥32 字符，SHA-512 摘要派生为 64 字节 HMAC-SHA512 签名密钥；JWT_SECRET 仅环境变量注入（SecurityProperties 无 setter） | JwtService.java:49-59、SecurityProperties.java |
| Access Token 默认有效期 | 24h（代码默认 86400000ms；测试配置 14400000ms=4h）；不续期，靠 Refresh 轮换 | SecurityProperties.java:133 |
| Refresh 轮换 TTL | 7d（auth:refresh:{uuid}），并发重放由 getAndDelete 语义保证仅首个请求生效 | api/admin-auth/.../service/AuthService.java（§4.3）、TokenService 契约 |
| Refresh 索引 TTL | 8d（auth:refresh-ids:{userId}，= 7d+1d） | AuthService.java 轮换落库、api/admin-api/.../service/TokenService.java:360 |
| 权限快照滑动续期 | TTL 7d，/check 成功后续期至 7 天（活跃滑动），快照缺失 fail-closed 401 | AuthService.java §4.4 |
| 会话空闲超时 | 默认 30 分钟（auth.idle-timeout-minutes，0=关闭），Lua 原子 GET-比较-SET 滑动续期 | application.yaml（auth.idle-timeout-minutes）、AuthService.java §4.2 |
| 空闲超时拉黑 | 超时 Token 按剩余 TTL 写入 token:blacklist:{jwt}，防「删键后重试」绕过 | AuthService.java §4.2 |
| Token 黑名单 TTL | Access Token 剩余有效期（登出/空闲超时两种写入方） | AuthService.java §4.7 |
| last-active 键 TTL | idle+1 分钟（auth:last-active:{userId}） | AuthService.java §4.7 |
| 401 审计限速 | 同 ip+path 每分钟 1 条（auth:401audit SETNX，path 截断 120 字符防注入） | AuthService.java §4.6 |
| Redis 6 类 key TTL 表 | permissions 7d 滑动 / refresh 7d / refresh-ids 8d / blacklist 剩余有效期 / last-active idle+1min / 401audit 1min | AuthService.java §4.7（Redis key 设计） |
| 路径授权判定顺序 | 5 步默认拒绝：mustChangePwd 拦截 → permit 清单 → 自助接口 → apiPaths 主鉴权（METHOD:/path + Ant 通配） → 菜单兜底（默认关） | AuthService.java §4.5 |
| fail-open 声明数 | 3 处（黑名单 Redis 故障、trusted-proxies 默认 RFC1918、401 审计限流 SETNX 失败），均为代码注释显式取舍 | AuthService.java §4.6 |
| 内部鉴权 | X-Internal-Token 定长比较（MessageDigest.isEqual）或 allow-path-prefixes（默认 /actuator,/error）；未配置 fail-closed | common/.../filter/InternalAuthFilterConfig.java |
| 身份头签名 | HMAC-SHA256(userId:ts, internalToken) + 时间窗 ±300s（MAX_SKEW_SECONDS），下游 ServletRequestUtil 验签采信 | common/.../util/ServletRequestUtil.java:40、gateway AuthFilter |
| 客户端 IP 采信 | TCP 直连 ∈ trusted-proxies（默认 loopback+RFC1918）时采信 X-Real-IP；IPv4 CIDR 位运算，IPv6 精确匹配 | api/admin-auth/.../support/TrustedClientIpResolver.java |
| 代码规模 | main 10 Java 文件 + 资源 3 + 测试 4（Testcontainers Redis 全链路集成测试） | inventory/admin-auth.md |

## 7. 已知缺口与注意点

| 类别 | 事实 |
| --- | --- |
| fail-open 面生产收敛 | 上述 3 处 fail-open 均为代码注释显式取舍；其中 trusted-proxies 默认含全部 RFC1918，生产必须经 Nacos 显式收敛 |
| permit-paths 变更需重启 | 注释明确「改后重启 admin-auth」，与网关白名单热更行为不同 |
| /check 不对外 | 不在网关白名单且不经对外路由；若误配对外路由，匿名流量会刷 RocketMQ 审计 |
| 菜单兜底默认关闭 | 迁移期接口中断时可临时 auth.menu-fallback-enabled=true，命中仅 WARN，需补 api_path 种子后关闭 |
| 无登录/防爆破代码 | 防爆破（验证码/账号锁/IP 限速）全部在 admin-api；本模块自身无独立限流（依赖网关） |
| 待运行时核实 | Nacos admin-auth.yaml 运行时生效值（端口/MQ 地址/idle-timeout/permit-paths）；部署清单环境变量注入情况 |

## 8. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-21 | 初版（ADV-35，ADV-39 独立验收 PASS WITH NOTES） |
| v1.1 | 2026-11-21 | 新增「技术指标」章节（ADV-41 三分法重构） |

## 9. 事实源

- docs/agents/v1-admin-docs/inventory/admin-auth.md（2026-11-21 盘点，主事实源）
- docs/agents/v1-admin-docs/inventory/admin-api.md、admin-gateway.md、common.md（补充上下文：登录链路归属、网关鉴权链、SecurityProperties/JwtService/内部鉴权）
- 仓库代码复核：api/admin-auth/src/main/java/com/aidemo/api/auth/controller/AuthController.java、service/AuthService.java、support/TrustedClientIpResolver.java、resources/application.yaml、resources/bootstrap.yaml、gateway/admin-gateway/src/main/java/com/aidemo/gateway/config/AuthProperties.java
