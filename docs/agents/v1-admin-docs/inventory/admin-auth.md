# admin-auth 模块盘点（ai-demo-v2）

> 盘点日期：2026-11-21 · 事实源：`api/admin-auth`（v2 当前代码）· v1 参考（只读）：`C:\Users\Administrator\IdeaProjects4\ai-demo\api\admin-auth`
> 本文件为后续需求/产品/技术文档的事实基础，仅记录代码现状，不含设计建议。登录（密码校验/验证码/防爆破）实现在 `api/admin-api`，不在本模块，为避免误述仅按代码事实注明归属。

## 1. 模块职责概述

- **服务定位**：认证与权限验证服务（网关的鉴权后端）。验证 JWT Access Token、按用户校验路径权限、管理 Refresh Token 轮换与 Token 黑名单；**不做登录、不发验证码、不直接查 MySQL**。
- **启动类**：`com.aidemo.api.auth.AuthApplication`，扫描 `com.aidemo.api.auth` + `com.aidemo.common`，`@EnableDiscoveryClient`。类注释明确「不依赖MySQL数据库，仅使用Redis进行鉴权」。
- **端口 / 上下文路径**：`server.port=8084`（application.yaml / bootstrap.yaml 一致兜底；Nacos `admin-auth.yaml` 可覆盖）；未配置 `server.servlet.context-path`，接口路径前缀 `/api/auth`，经网关路由 `admin-auth` → `lb://admin-auth`（`Path=/api/auth/**`）。
- **依赖中间件**：
  - Redis（`spring-boot-starter-data-redis`，无 MySQL 依赖；pom 显式排除 common 传递的 mybatis-spring-boot-starter 与 spring-boot-starter-jdbc；application.yaml 再排除 DataSourceAutoConfiguration / MybatisPlusAutoConfiguration）：权限快照、Refresh Token、Token 黑名单、401 审计限速、会话活跃键；
  - Nacos：配置中心（`admin-auth.yaml` + `nacos-common.yaml`）+ 注册中心；
  - RocketMQ（rocketmq-spring-boot-starter 2.3.2，`RocketMQConfig` 手动建 producer/template，因该 starter 在 Spring Boot 4.x 下不能自动装配）：鉴权失败审计消息生产方；
  - Zipkin/Brave 链路追踪、Actuator + Micrometer Prometheus（`/actuator/prometheus`）。
- **代码规模**：主代码 10 个 Java 文件（AuthApplication + config 4 + controller 1 + service 1 + support 1 + vo 2）+ 资源 3 + 测试 4（AuthServiceTest / TrustedClientIpResolverTest 单测、AuthIntegrationTest Testcontainers+Redis 全链路、application-test.yml），全模块 13 个代码文件，逐个核读过。
- **Jackson3Config**：全局 Long→String 序列化（Jackson 3 SimpleModule），防雪花 ID 精度丢失；`/check` 响应经网关 Jackson 3 反序列化，String→Long 算子已在 data-bi→warehouse 链路实证兼容（代码注释）。

## 2. 全部端点清单

统一响应包装 `Result{code,message,data}`（common 模块）。除 `/health` 外均为 POST、`application/json`。`/check` 为网关专用内部接口（网关经服务发现直连，不经对外路由；`/check` 不在网关白名单，对外开放只会被匿名调用刷 RocketMQ 审计——网关 AuthProperties 注释原文）。

| HTTP 方法 | 完整路径 | 功能 | 请求关键字段 | 响应关键字段 | 备注 |
|---|---|---|---|---|---|
| POST | /api/auth/check | 网关每请求调用：验证 token + 路径权限检查 | Header `Authorization: Bearer <JWT>`（**token 只从该头取，不接受 body 传 token**）；body 可选 `{path(≤500), method(≤16,大写)}` | 成功 `code=200`：`data{userId, username, permCodes[]}`；401「未登录或token已过期」/「token无效或已过期」；403「权限不足」附 `data{userId,username}`；403「鉴权请求缺少目标路径」（path 缺失 fail-closed） | 高频内部接口，不加 @OperationLog；失败走 access-audit-log 审计（见 §3.5） |
| POST | /api/auth/refresh | Refresh Token 换新 Access Token（等保 2.0） | body `{refreshToken(≤64,必填)}` | 成功 `data{token(新Access), refreshToken(新,轮换), userId, username, permCodes[], apiPaths[]}`；401「Refresh Token 无效或已过期，请重新登录」 | `@OperationLog(module="认证", operation="刷新登录令牌")`；每次刷新**轮换**：旧 Refresh Token 立即作废 |
| GET | /api/auth/health | 健康检查 | 无 | `data="Auth service is running"` | 在网关白名单内 |

无登出端点：登出在 admin-api `POST /api/admin/user/logout`（网关白名单内），见 §3.4。

## 3. 认证机制细节

### 3.1 令牌体系与登录流程（登录不在本模块）

- 双 Token：Access Token = JWT（HS512），Refresh Token = 去连字符 UUID。测试配置 `aidemo.security.jwt.expiration-ms=14400000`（4h）；`SecurityProperties` 代码默认 86400000ms（24h）。Refresh Token TTL 7 天（admin-api TokenService 写入，admin-auth `REFRESH_TOKEN_TTL_DAYS=7` 读取侧对齐）。
- JWT 密钥：环境变量 `JWT_SECRET`（SecurityProperties 刻意不提供 setter，防 Nacos 占位密钥覆盖环境变量）；至少 32 字符，common `JwtService` 用 SHA-512 派生为 64 字节 HMAC-SHA512 签名密钥。claims：`userId`、`username`，subject=userId。
- 登录（归属 admin-api `SysUserController.login`/`SysUserService`，供理解 /check 上下文）：BCrypt(strength=10) 校验密码；图形验证码 `GET /api/admin/user/captcha`（网关白名单），Redis `captcha:login:{key}` TTL 120s，一次性消费；账号维度失败 5 次锁 30 分钟（`login:fail:{username}`，Lua 原子 INCR+TTL），IP 维度 15 分钟 20 次（`login:fail:ip:{sha256(ip)}`，用户不存在类失败也计入）；新账号/管理员重置/超 90 天未改密 → 权限快照 `mustChangePwd=true`。
- admin-auth 自身**无登录/验证码/防爆破代码**，`/check` 只验证已签发的 JWT。

### 3.2 会话/Token 机制

- **token 头**：仅 `Authorization: Bearer <JWT>`。JWT 签名离线验证（不依赖 Redis），黑名单/权限/空闲超时查 Redis。
- **validateToken 五步**（AuthService）：① 黑名单检查（`token:blacklist:{jwt}` 存在即拒；Redis 故障 fail-open，注释声明取舍：已注销 Token 存活至自然过期，ERROR 接入告警流）→ ② JWT 签名验证（`JwtService.validateToken`）→ ③ 读权限快照（`auth:permissions:{userId}`，缺失/损坏/Redis 异常 → null → 401 要求重登，不以空权限放行）→ ④ 会话空闲超时（`auth.idle-timeout-minutes` 默认 30，0=关闭；`auth:last-active:{userId}` Lua 原子 GET-比较-SET 滑动续期；超时则把当前 Token 按剩余 TTL 拉黑，防「删键后重试当首次活跃」绕过）→ ⑤ 活跃会话续期权限快照 TTL 至 7 天（先校验后续期，防已超时 Token 续命）。
- **续期策略**：Access Token 本身不续期，靠 Refresh 轮换。`POST /refresh`：读旧 refreshToken（不先删，全部成功后才消费，避免双 token 全失）→ 解析 userId（兼容 Number/String，因 admin-api 全局 Long→String 序列化）→ 生成新 Access Token + 读权限快照（缺失则消费旧 token 并 401 要求重登）→ 轮换落库：写新 `auth:refresh:{uuid}`（TTL 7d）、加入 `auth:refresh-ids:{userId}` 索引（TTL 8d）、删旧 token 键、从索引摘除旧值 → 重置 `auth:last-active` → 续期权限快照 TTL。
- **并发重放保护**：注释说明并发重放由 DEL（getAndDelete 语义）保证，仅首个到达标记的请求继续。
- **mustChangePwd**：权限快照内标记，`checkPermission` 前置拦截：完成改密前仅放行 `/api/admin/user/logout`、`/api/admin/menu/current`、`/api/admin/user/password`，其余 403 并计入越权审计（后端强制拦截点，前端路由守卫可被绕过）。

### 3.3 权限数据与路径授权

- 权限快照由 admin-api 登录时写入 `auth:permissions:{userId}`（JSON：`{menuPaths[], permCodes[], apiPaths[], mustChangePwd}`，TTL 7d 滑动续期）。菜单/权限点来自 MySQL `sys_menu`/`sys_permission`（经角色关联），写入侧见 admin-api TokenService；admin-auth 只读快照。快照解析兼容旧版纯菜单列表格式。
- `/check` 成功响应下发 `userId/username/permCodes[]`；`/refresh` 额外下发 `apiPaths[]`。**菜单树/权限点不在 admin-auth 下发**（前端菜单由 admin-api `/api/admin/menu/current` 提供）。
- 路径授权判定顺序（默认拒绝）：① mustChangePwd 拦截 → ② permit 放行清单（`auth.permit-paths` Nacos 可覆盖，默认：BI 面板 my-published/published/home、menu/current、message 前缀、user/guide/ 前缀、dept tree/list、role list、role-group list、monitor alert-event unread/read；前缀匹配）→ ③ 登录用户自助接口（menu/current、user/password、user/profile 及 /profile/ 前缀，按登录身份过滤不构成越权）→ ④ apiPaths 主鉴权（支持 `METHOD:/path` 方法限定 + Ant 通配符 `**`/`?`/`{}`；无方法前缀时精确或「pattern+/"」前缀匹配，防 /api/user-group 被 /api/user 误匹配）→ ⑤ 菜单兜底 `auth.menu-fallback-enabled` **默认关闭**（等保 2.0 B2-A4 默认拒绝，命中仅 WARN 提示 api_path 缺口；迁移期可临时打开）。

### 3.4 登出（归属 admin-api）

- admin-api `POST /api/admin/user/logout`（网关白名单）：Access Token 按 TTL=剩余有效期写入 `token:blacklist:{jwt}`；同时注销 refreshToken（body 提供则精确注销）、按 `auth:refresh-ids:{userId}` 索引吊销该用户全部 Refresh Token、清除 `auth:permissions:{userId}`。admin-auth 的 `isTokenBlacklisted` 负责在 /check 时拒绝黑名单 Token。

### 3.5 鉴权失败审计（RocketMQ）

- /check 的 401（未登录/无效/空闲超时）与 403（越权/缺 path）发 `access-audit-log` Topic（async + SendCallback；rocketMQTemplate 为 @Nullable，MQ 不可用不影响鉴权）。消息字段：messageId（UUID，消费端幂等）、logType=AUTH_FAILURE、userId/username、accessUri、httpMethod、ip、userAgent、requiredPerm（失败原因）、statusCode（401/403）、success=false、requestId（X-Request-Id 透传）。
- 401 审计限速：同 `ip+path` 每分钟至多 1 条（`auth:401audit:{ip}:{path}` SETNX 1min；限流失败放行保证审计不丢；path 截断 120 字符 + 去 \r\n 防 key 膨胀/注入）。
- 客户端 IP：`TrustedClientIpResolver`（N16）——仅当 TCP 直连对端 ∈ `aidemo.security.client-ip.trusted-proxies`（默认 loopback + RFC1918 全放行，fail-open；启动打 WARN 提示生产显式收敛）采信网关 AuthFilter 透传的 `X-Real-IP`，否则回退 remoteAddr，防直连 8084 伪造审计 IP。IPv4 CIDR 位运算匹配；IPv6 仅精确匹配。

## 4. 与网关/其他服务的协作

- **调用链**：客户端 → njet（注入 X-Real-IP）→ admin-gateway:8080 `AuthFilter`（order HIGHEST+3）：路径解码（≤3 次 %XX 还原）+ 可疑路径拒绝（点段/双斜杠/反斜杠/分号参数，防白名单穿越）→ 无条件剥离 6 个外部身份头（X-Operator-Id/X-User-Id/X-User-Sig/X-User-Ts/X-Operator-Name/X-Username）→ 白名单放行（`gateway.auth.whitelist-paths`：/api/admin/user/login、/api/admin/user/logout、/api/admin/user/captcha、/api/auth/health、/api/auth/refresh、/favicon.ico）→ 其余提取 Bearer token 调 `lb://admin-auth/api/auth/check`（body 带 path+method；fallback `http://localhost:8084` 直连；连接 3s/响应 5s 超时，超时不兜底直接 503）。
- **网关↔auth 请求头**：转发原始 `Authorization`、`X-Internal-Token`（服务间共享令牌）、`X-Gateway-Verified: 1`（GatewayMarkerFilter 注入；admin-auth 侧 InternalAuthFilter 仅认 X-Internal-Token，Marker 头不再单独放行）、`X-Real-IP`、`X-Request-Id`。
- **admin-auth 侧入站防护**（common 装配，auth 默认开启）：`internalAuthFilter`（order 1）——`X-Internal-Token` 与 `aidemo.internal-token` 定长比较一致或路径命中 `aidemo.internal-auth.allow-path-prefixes`（默认 /actuator,/error）放行，否则 403；`identityHeaderGuardFilter`（order 0）——携带 X-User-Id/X-Operator-Id 但签名缺失/非法 401。未配置令牌且未显式关闭（`aidemo.internal-auth.enabled=false` 仅本地调试）时全部拒绝（fail-closed）。
- **响应决策（fail-closed）**：/check 响应缺 code 或 code=200 但缺 userId 一律 401（旧实现 fail-open 已修）；code=403 → 403 越权（透传 auth data 用于审计）；code=503 → 503（认证服务不可用时不返回 401，防前端误清登录态踢全员下线）；其余 → 401。
- **身份下发**：鉴权通过后网关回写身份头 `X-Operator-Id`/`X-User-Id`/`X-Operator-Name`/`X-Username` + `X-User-Ts`（秒级时间戳）+ `X-User-Sig`（HMAC-SHA256(userId:ts, internalToken) 十六进制小写），并写 exchange 属性 `aidemo.gateway.authUserId`（限流等下游组件的身份唯一来源，不得读入站头——身份红线）。下游 Servlet 服务凭 `ServletRequestUtil.identityHeadersTrusted` 校验签名。
- **限流联动**：网关 Redis 令牌桶 KeyResolver：认证用户 `user:{userId}`（取 exchange 属性）/匿名按可信代理门控解析的客户端 IP。
- **响应加密联动**：`SecurityProperties.sm4WhitelistPaths` 含 /api/auth/refresh、/api/auth/health、/api/auth/check、/api/admin/user/logout（登录/注册不豁免，必须 SM4 加密）——SM4 上下行加解密在网关 Sm4DecryptFilter/Sm4ResponseEncryptFilter 完成，admin-auth 收到的已是明文。
- **其他消费方**：admin-log 消费 `access-audit-log` Topic 落库；admin-api 登录签发 JWT/Refresh Token/权限快照（写入侧契约对齐：REFRESH_TOKEN 前缀/索引前缀/7d TTL），禁用/删除/重置密码时调 `invalidateUserRefreshTokens`/`evictPermissionCache`，权限变更调 `refreshPermissionCache`（重建而非删快照，防改权限误伤会话）。

## 5. 数据表与缓存 key 设计

- **数据表**：无。admin-auth 不连 MySQL（pom 排除 + autoconfigure 排除双重保险）。权限源数据在 admin-api 侧的 `sys_menu`/`sys_permission`/`sys_user`/`sys_user_role` 等（不属于本模块）。
- **Redis key**（全部 admin-auth 读/写侧事实）：

| Key | 类型 | TTL | 写入方 | 用途 |
|---|---|---|---|---|
| `auth:permissions:{userId}` | String(JSON: menuPaths/permCodes/apiPaths/mustChangePwd) | 7d，活跃滑动续期 | admin-api TokenService | 权限快照；缺失=会话失效 401 |
| `auth:refresh:{uuid}` | String(JSON: userId/username) | 7d | admin-api 创建 / admin-auth 轮换 | Refresh Token 本体 |
| `auth:refresh-ids:{userId}` | SET | 8d | 两端契约一致 | 按用户吊销索引 |
| `token:blacklist:{jwt}` | String("idle-timeout"/"1") | Access Token 剩余有效期 | admin-api（登出）/ admin-auth（空闲超时拉黑） | 已注销/超时 Token 立即失效 |
| `auth:last-active:{userId}` | String(ms 时间戳) | idle+1 分钟 | admin-auth（Lua 原子） | 会话空闲超时判定 |
| `auth:401audit:{ip}:{safePath}` | String("1") | 1min | admin-auth（SETNX） | 401 审计限速 |

- 关联 key（登录侧，admin-api）：`captcha:login:{key}`（120s）、`login:fail:{username}`（30min 锁定窗口）、`login:fail:ip:{sha256(ip)}`（15min 窗口 20 次）、`session:reg:{userId}`（ZSet，SEC-014 并发会话上限，默认 0=不限制）、`profile:edit:{userId}`（5min）。

## 6. 安全相关注意点（代码事实，不臆测）

- **fail-closed 设计**：path 缺失 403；/check 响应缺 code/缺 userId → 网关 401；权限快照缺失/损坏 → 401 重登；内部鉴权未配令牌全部拒绝；Origin: null 默认拒绝（网关）。
- **fail-open 例外（代码注释显式声明）**：① Token 黑名单校验遇 Redis 故障放行（可用性优先，TTL=剩余有效期限窗）；② TrustedClientIpResolver 默认可信列表含全部 RFC1918（fail-open，生产需 Nacos 显式收敛，启动 WARN）；③ 401 审计限流失败放行（保审计不丢）。
- **防爆破/限流**：登录侧账号锁 5 次/30min + IP 20 次/15min + 图形验证码 + 网关 Redis 令牌桶；/check 的 401 审计限速防审计消息洪泛。admin-auth 自身无独立限流（依赖网关）。
- **防伪造**：入站 6 身份头无条件剥离+回写签名；X-Real-IP 可信代理门控；白名单段边界匹配（防 /loginAttack 绕过）；路径解码+点段/分号参数消除；401audit key 截断+去控制字符。
- **Token 生命周期**：Refresh Token 单次使用轮换（泄露后无法长期重放）；轮换 token 登记进吊销索引；空闲超时拉黑；登出即吊销全部 Refresh Token + 清权限快照。
- **密码相关**：密码历史最近 5 条不重复、复杂度校验、90 天有效期强制改密、BCrypt(strength=10)——均在 admin-api；admin-auth 无密码逻辑。
- **可观测性**：logback 双通道（普通日志 neverBlock=true 可丢；ERROR 通道 neverBlock=false 不丢，保审计证据）；日志含 traceId；RocketMQ 消息带 messageId 供消费端幂等。
- **测试保障**：AuthServiceTest（单测）、TrustedClientIpResolverTest（CIDR 边界）、AuthIntegrationTest（Testcontainers Redis 全链路：JWT→权限→黑名单→Refresh，无 Docker 自动跳过）。

## 7. 与 v1 的差异线索

- `git diff --no-index` 逐文件比对：**v2 `api/admin-auth/src`（含全部 13 个文件）与 v1 完全一致，无任何内容差异**；pom.xml 仅 Maven 坐标不同（groupId `com`→`ai.demo`、version `0.0.1-SNAPSHOT`→`1.0-SNAPSHOT`、补 relativePath）。
- 结论：v2 的 admin-auth 是 v1 的整体平移（多模块化迁移），当前代码内没有 v2 特有改动；上述所有认证/授权行为在 v1 同样存在。

