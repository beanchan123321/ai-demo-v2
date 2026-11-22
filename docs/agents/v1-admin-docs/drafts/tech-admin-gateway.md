# admin-gateway 技术开发文档

> 版本：v1.0 · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先；已通过独立验收（PASS WITH NOTES，2026-11-21）。
> 事实源：docs/agents/v1-admin-docs/inventory/admin-gateway.md（盘点 2026-11-21）+ 仓库代码复核（application.yaml / 8 个过滤器 order 现读）。

## 1. 模块概述

admin-gateway 是平台唯一 HTTP 边缘入口（spring.application.name=admin-gateway，启动类 com.aidemo.gateway.UserGatewayApplication，Spring Cloud Gateway WebFlux 响应式网关），承担：路由转发、统一鉴权（token 校验转发 admin-auth）、HTTP 方法白名单、CSRF 同源兜底、XSS 内容检测、SM4 双向传输加密、下载安全响应头、限流键解析、访问日志与鉴权失败审计（RocketMQ）、统一异常响应。网关只做「校验转发」，不签发 token，不连数据库。

| 项 | 值 | 说明 |
| --- | --- | --- |
| 启动类 | com.aidemo.gateway.UserGatewayApplication | @EnableDiscoveryClient，扫描 com.aidemo.gateway + com.aidemo.common（依赖 common 的 SecurityProperties/Sm4Util/IpCidr/TimeZones 等） |
| 端口 | 8080 | server.port |
| 数据库 | 无 | autoconfigure 排除 DataSourceAutoConfiguration / MybatisAutoConfiguration |
| 依赖中间件 | Nacos、Redis、RocketMQ | Nacos discovery + config（NACOS_SERVER_ADDR，默认 localhost:8848），路由目标全部 lb://服务名 走 LoadBalancer；Redis（REDIS_HOST/REDIS_PORT，默认 localhost:6379）供限流 KeyResolver；RocketMQ（name-server 兜底 localhost:9876）投递审计日志 |
| 可观测 | Actuator 仅暴露 health/info/prometheus；health show-details: never（等保 B3-13，只返回总体状态）；micrometer-prometheus + zipkin(brave) | 网关端点会输出完整路由表与内部服务名，不对公网暴露 |
| 配置来源 | spring.config.import：optional:nacos:admin-gateway.yaml + optional:nacos:nacos-common.yaml；bootstrap.yaml 兜底连接信息；refresh-enabled: true | spring.config.import / bootstrap 均为 optional——Nacos 不可用时以本仓库 application.yaml 兜底启动，路由与 CORS 均有本地兜底值 |
| 日志注意 | gateway/reactor.netty 不能开 DEBUG | 会打印全量请求头（含 Authorization JWT），属敏感信息泄露 |
| v1 → v2 | src 下全部 25 个文件（16 主代码 + 4 资源 + 5 测试）SHA256 与 v1 逐字节一致 | v2 未做任何源码级改造，属原样迁移；pom 仅 GAV 坐标变化 |

## 2. 路由清单（共 7 条）

路由来源：Nacos admin-gateway.yaml 优先（正常加载时覆盖本地），以下为仓库内置兜底；未配置 default-filters。Nacos 侧真实路由表不进仓库。所有路由 URI 均为 lb:// 前缀（服务发现负载均衡），全部只有 Path 断言，无权重/Header/Method 等其他断言，无 per-route filter。

| id | 目标服务 | 路径断言 | 过滤器 |
| --- | --- | --- | --- |
| admin-api | lb://admin-api | /api/admin/** | 无路由级过滤器（注释明确：生产关闭 springdoc，不为 /v3/api-docs 保留路由） |
| admin-auth | lb://admin-auth | /api/auth/** | 同上 |
| admin-log | lb://admin-log | /api/log/** | 同上 |
| monitor-service | lb://monitor-service | /api/monitor/** | 同上 |
| data-bi | lb://data-bi | /api/bi/** | 同上 |
| data-warehouse | lb://data-warehouse | /api/warehouse/** | 同上 |
| terminal-monitoring | lb://terminal-monitoring | /api/terminal-monitoring/** | 同上（注释：terminal-service 路由已随服务下线删除） |
## 3. 全局过滤器链（8 个过滤器，执行顺序按 order 从小到大）

网关共 8 个 GlobalFilter + 1 个异常处理器（GatewayExceptionHandler，@Order(-2)）。执行顺序（HIGHEST_PRECEDENCE = -2147483648；order 值经源码现读核对）：

| 顺序 | 过滤器 | 职责摘要 |
| --- | --- | --- |
| HIGHEST_PRECEDENCE（最先） | GatewayMarkerFilter | 剥离入站 X-Gateway-Verified / X-Internal-Token，注入 X-Gateway-Verified: 1 与（若配置）X-Internal-Token（aidemo.internal-token），供下游 InternalAuthFilter 判定流量来源 |
| HIGHEST_PRECEDENCE（并列最先） | Sm4DecryptFilter | 上行 SM4 解密：POST/PUT 一律处理，DELETE/PATCH 带 body 或 chunked 时处理；强制加密开关 aidemo.security.require-sm4-encryption（白名单 aidemo.security.sm4-whitelist-paths，默认豁免 logout/refresh/health/check/favicon，登录不豁免） |
| +1 | HttpMethodWhitelistFilter | HTTP 方法白名单 aidemo.security.allowed-methods，默认 GET/POST/HEAD/OPTIONS，否则 405+Allow 头 |
| +2 | SecurityCheckFilter | CSRF 同源兜底（写方法校验 Origin/Referer 与 Host 主机名，忽略端口；Origin: null 默认拒绝，gateway.security-check.allow-null-origin 可放行）+ XSS 检测（query/头/body，body 扫前 64KB、聚合上限 10MB）；BI 路径 body 跳过（gateway.security-check.bypass-paths） |
| +3 | AuthFilter | 核心鉴权 + 身份头签发（见 §4） |
| +4 | GlobalLogFilter | 全量访问日志（doFinally，含 error 信号）；跳过 OPTIONS 与 /actuator；query 脱敏 |
| +4 | Sm4ResponseEncryptFilter | 下行 SM4 响应加密（开关 aidemo.security.sm4-response-encryption 默认关；/api/** JSON/text-plain，SSE/二进制/空体/超限 64MB 跳过；豁免路径 sm4-response-encrypt-exclude-paths 默认 /api/warehouse/publish-api/open） |
| -200 | DownloadSecurityHeaderFilter | 所有响应加 X-Content-Type-Options: nosniff；下载类 Content-Type 补 Content-Disposition: attachment 与 Content-Security-Policy: sandbox |

限流：RateLimiterConfig 提供 Redis 令牌桶 KeyResolver（ipKeyResolver @Primary：认证请求按 AuthFilter 校验后写入的 exchange 属性 aidemo.gateway.authUserId 作 user:<id> 键，未认证回退 ClientIpUtil 真实 IP；userKeyResolver 备选）。但 application.yaml 路由未配置 RequestRateLimiter / RedisRateLimiter filter，当前限流实际未生效（KeyResolver Bean 在仓库内也无引用点，依赖已引入 spring-data-redis-reactive，属「就绪未挂载」状态）。
## 4. 鉴权链与白名单（AuthFilter 细节）

流程：路径规范化防御（多重解码还原最多 3 次；点段/双斜杠/反斜杠/分号路径参数一律 400 拒绝，防白名单穿越）→ 无条件剥离 6 个身份头（X-Operator-Id / X-User-Id / X-User-Sig / X-User-Ts / X-Operator-Name / X-Username）→ 白名单放行或进入鉴权。

白名单（AuthProperties，prefix gateway.auth，Nacos 可热更新，代码兜底值）：/api/admin/user/login、/api/admin/user/logout、/api/admin/user/captcha、/api/auth/health、/api/auth/refresh、/favicon.ico。/api/auth/check 不进白名单（网关经服务发现直连 admin-auth 不走路由；开放会被匿名刷 RocketMQ 审计）。

### 4.1 鉴权链（非白名单请求）

| 步骤 | 事实 |
| --- | --- |
| ① 提取 token | 提取 Authorization Bearer token（缺失/空 → 401「未登录或token已过期」+ AUTH_FAILURE 审计） |
| ② 转发校验 | POST lb://admin-auth/api/auth/check，body {path, method}；请求头带 Bearer token、X-Internal-Token、X-Gateway-Verified:1、透传 X-Real-IP 与 X-Request-Id；WebClient 连接超时 3s / 响应超时 5s |
| ③ 兜底 | lb 解析失败（无实例）兜底直连 authServiceUrl（默认 http://localhost:8084，与 admin-auth 端口一致）；超时类错误不再兜底，直接 503 |
| ④ fail-closed 应答 | 缺 code 字段或缺 userId 一律 401；code=200 回写身份头；403/503 特判透传；其余 code 一律 401。/check 响应缺 code 或 code=200 但缺 userId 一律 401（旧实现 fail-open 已修）；code=503 → 503（认证服务不可用时不返回 401，防前端误清登录态踢全员下线） |
| ⑤ 身份头回写 | 鉴权通过后写入（覆盖已剥离的伪造头）：X-Operator-Id / X-User-Id（=userId）、X-Operator-Name / X-Username（=username）、X-User-Ts（秒级时间戳）、X-User-Sig（HMAC-SHA256(userId+":"+ts, internalToken) 十六进制小写，internalToken 为空则签名为空串）。下游凭 X-User-Sig 验证身份头确由网关签发（ServletRequestUtil.getOperatorId） |
| ⑥ exchange 属性 | 同步写 aidemo.gateway.authUserId（限流等下游组件的身份唯一来源，不得读入站头——身份红线） |

### 4.2 客户端 IP 解析（ClientIpUtil，限流键与审计共用）

仅当 TCP 直连地址命中 gateway.auth.trusted-proxies（默认空列表，支持精确 IP 与 IPv4 CIDR，复用 common IpCidr）才信任 XFF/X-Real-IP；XFF 自右向左 trusted-walk 取第一个不可信跳点，否则一律 TCP remoteAddress。结果仅用于限流键与审计展示，不作为鉴权依据。

### 4.3 审计（RocketMQ）

AuthFilter 鉴权失败（401/403/503）与 GlobalLogFilter 全量访问日志，统一经 AuditLogSender 异步投 RocketMQ topic access-audit-log；发送失败入有界内存队列（10000 条）每 5s 重试，单条最多 5 次、队列满或超限丢弃并按分钟告警；消息带 UUID messageId 供消费端幂等去重。401 审计在 admin-auth 侧另有 ip+path 每分钟 1 条的 Redis SETNX 限速。

### 4.4 与 admin-auth 的分工

| 分工点 | 事实 |
| --- | --- |
| token 校验 | 网关不解析/校验 JWT 内容，把 Bearer token 原样转发给 admin-auth POST /api/auth/check（body 带 path+method），由 admin-auth 完成验签（authService.validateToken）与路径权限判定（checkPermission，path 缺失时 admin-auth 侧也 fail-closed 403） |
| 登录/refresh | 登录/签发在 admin-api 侧完成（白名单放行 /api/admin/user/login），网关不参与 token 生成；refresh 在 admin-auth POST /api/auth/refresh（白名单放行，网关不校验 refresh token） |
| 契约 | 网关对鉴权结果做 fail-closed 契约校验（缺 code/缺 userId 视为失败）并负责把可信身份回写为内部头 + 签名 |
| /check 侧约束 | 仅接受 Authorization 头（不接受 body 传 token）；401/403 自身也投 access-audit-log（401 有 ip+path 每分钟 1 条限速）；对网关透传的 X-Real-IP 只在 TCP 对端属于其 aidemo.security.client-ip.trusted-proxies（默认 loopback+RFC1918）时采信 |
| /api/auth/check 可达性 | 不在鉴权白名单，前端直接访问会被 AuthFilter 拦截要求 token；正常前端流量经 /api/auth/** 路由仅触达 health/refresh |

### 4.5 跨域（CORS）

SCG 原生 globalcors 唯一机制（自定义 CorsFilter 已删除），本地兜底配置 allowedOriginPatterns 仅 http://127.0.0.1:3000 与 http://localhost:3000，allowedMethods "*"、allowedHeaders "*"、allowCredentials true、maxAge 3600；exposedHeaders 强制暴露 Authorization/Content-Type/Content-Disposition/X-Encrypt-Type（前端靠后者识别 SM4 加密响应）。Nacos 加载成功时以 Nacos 配置为准。
## 5. 异常处理与统一响应格式

GatewayExceptionHandler（@Order(-2) 接管全部未捕获异常），输出 Result 形状 JSON：{"code":N,"message":"...","data":null}，Content-Type 显式 charset=UTF-8；完整异常细节只进网关日志，不回显内部服务名/堆栈（渗透测试整改项）。各过滤器短路响应同风格（手写 JSON，ObjectMapper 序列化防注入）：AuthFilter 401/403/400/503 用 {code,message} 两字段；SecurityCheckFilter 403 带 {code,message,data:null,timestamp}（ISO 时间，Asia/Shanghai）；Sm4DecryptFilter / HttpMethodWhitelistFilter 用三字段含 data:null；SM4 解密失败统一 400「数据校验失败，请刷新页面后重试」（细节不外露）。下游正常业务响应走 common 的 Result 包装，网关不做二次包装。

| 场景 | 状态码 | 文案 |
| --- | --- | --- |
| LB 无实例（No servers available / Unable to find instance） | 503 | 服务暂时不可用，请稍后重试 |
| 路由不存在（NotFoundException） | 404 | 请求的资源不存在 |
| 超时 | 504 | 服务响应超时，请稍后重试 |
| 连接失败（refused/reset） | 503 | 服务暂时不可用，请稍后重试 |
| ResponseStatusException | 按状态映射（401/403/404/405 有准确文案） | 401=未登录或登录已过期…、403=没有访问权限、404=请求的资源不存在、405=请求方法不支持 |
| 其余未预期异常 | 500 | 系统繁忙，请稍后重试 |

## 6. 配置与部署要点

| 项 | 说明 |
| --- | --- |
| Nacos 可覆盖项 | 路由表（本地 7 条为兜底）、globalcors CORS 配置、gateway.auth.whitelist-paths（白名单热更新）、gateway.auth.trusted-proxies（默认空列表）、gateway.auth.authServiceUrl（默认 http://localhost:8084）、gateway.security-check.*（allow-null-origin 默认拒、bypass-paths）、aidemo.security.allowed-methods（默认 GET/POST/HEAD/OPTIONS）、aidemo.security.require-sm4-encryption、aidemo.security.sm4-whitelist-paths、aidemo.security.sm4-response-encryption、aidemo.security.sm4-response-encrypt-exclude-paths、rocketmq.name-server |
| 白名单热更 | gateway.auth 前缀配置经 Nacos refresh-enabled: true 热更新（与 admin-auth permit-paths 需重启不同） |
| 环境变量 | NACOS_SERVER_ADDR（默认 localhost:8848）、REDIS_HOST/REDIS_PORT（默认 localhost:6379）、JWT_SECRET/SM4_KEY（经 common SecurityProperties，仅环境变量注入，Nacos 占位值不生效）、AIDEMO_INTERNAL_TOKEN / aidemo.internal-token（服务间令牌）；本文档不记录任何密钥值 |
| 内部令牌注意 | aidemo.internal-token 默认空串时 GatewayMarkerFilter 不注入 X-Internal-Token，此时下游 InternalAuthFilter 需要 X-Gateway-Verified 头才能放行 |
| CORS 生产 | 兜底仅本机 3000 端口，生产域名需 Nacos 覆盖 |
| 可观测 | actuator 仅 health/info/prometheus；health 只返回总体状态（show-details: never） |
| 部署形态 | v2 多模块微服务，gateway 聚合下 spring-boot-maven-plugin 模块级启用，package 产出可直接 java -jar 的可执行 jar；start-gateway.bat 仍硬编码 v1 路径与 0.0.1-SNAPSHOT jar 名（迁移遗留痕迹，与 v2 1.0-SNAPSHOT 不符）——已修正（2026-11-22，ADV-117） |

## 7. 技术指标

> 以下为设计指标与静态参数，未含压测实测数据；全部数值取自仓库代码常量/配置兜底值与 2026-11-21 盘点，路由表与 CORS 等 Nacos 可覆盖项以运行时配置为准。

| 指标 | 数值 | 出处 |
| --- | --- | --- |
| 服务端口 | 8080（server.port） | gateway/admin-gateway/src/main/resources/application.yaml |
| 路由规模 | 7 条（admin-api / admin-auth / admin-log / monitor-service / data-bi / data-warehouse / terminal-monitoring），全部 lb:// + 仅 Path 断言，无路由级过滤器 | application.yaml（本地兜底路由表）、本文 §2 |
| 全局过滤器链 | 8 个 GlobalFilter + 1 个异常处理器（@Order(-2)）；执行顺序：Marker（剥伪头）→ SM4 解密 → +1 方法白名单 → +2 CSRF/XSS → +3 鉴权 → +4 访问日志 → +4 SM4 响应加密 → -200 下载安全头 | 本文 §3（源码 order 现读） |
| 鉴权超时 | WebClient 连接 3s / 响应 5s（CONNECT_TIMEOUT_MILLIS=3000 / responseTimeout 5s），超时不兜底直接 503 | gateway/.../filter/AuthFilter.java:93-95 |
| 鉴权白名单 | 6 条：login、logout、captcha、/api/auth/health、/api/auth/refresh、/favicon.ico（AuthProperties 兜底，Nacos 热更） | gateway/.../config/AuthProperties.java:30-37 |
| 方法白名单 | GET/POST/HEAD/OPTIONS（aidemo.security.allowed-methods 默认值），其余 405+Allow 头 | filter/HttpMethodWhitelistFilter.java |
| 路径规范化防御 | 多重解码最多 3 次；点段/双斜杠/反斜杠/分号路径参数一律 400；白名单匹配为段边界语义（防 /loginAttack 绕过 /login） | filter/AuthFilter.java:399、446 |
| 身份头剥离 | 无条件剥离 6 个入站身份头（X-Operator-Id/X-User-Id/X-User-Sig/X-User-Ts/X-Operator-Name/X-Username），校验通过后回写 | AuthFilter.java §4 流程 |
| 身份头签名 | X-User-Sig = HMAC-SHA256(userId:ts, internalToken) 十六进制小写；下游 ±300s 时间窗校验 | AuthFilter.java:295-303、common ServletRequestUtil |
| SM4 上行加密 | 开关 aidemo.security.require-sm4-encryption；白名单 5 条默认（logout/refresh/health/check/favicon），登录不豁免；请求体聚合上限 10MB（MAX_BODY_AGGREGATE_BYTES） | filter/Sm4DecryptFilter.java:54、common SecurityProperties.java:83-88 |
| SM4 下行加密 | 开关默认关（sm4ResponseEncryption=false）；超 64MB 阈值（sm4ResponseEncryptMaxBytes）明文透传，豁免 /api/warehouse/publish-api/open | SecurityProperties.java:46、filter/Sm4ResponseEncryptFilter.java |
| XSS 检测 | query/头/body 扫前 64KB（MAX_BODY_CHECK_BYTES），body 聚合上限 10MB | filter/SecurityCheckFilter.java:45-48 |
| 审计限速 | 鉴权失败审计（AUTH_FAILURE）经 RocketMQ 异步投递；401 类在 admin-auth 侧同 ip+path 每分钟 1 条限速 | AuthFilter.java §4.3、admin-auth §4.6 |
| 审计重试补偿 | 发送失败入有界内存队列 10000 条（BUFFER_CAPACITY），每 5s 重试（RETRY_INTERVAL_SECONDS），单条 ≤5 次、单轮 ≤500 条，超限丢弃并 60s 节流告警 | filter/AuditLogSender.java:32-40 |
| CORS 策略 | 本地兜底 allowedOriginPatterns 仅 http://127.0.0.1:3000 与 http://localhost:3000，methods/headers "*"、allowCredentials true、maxAge 3600；exposedHeaders 强制暴露 X-Encrypt-Type 等 4 个头 | application.yaml globalcors、本文 §4.5 |
| 限流 | Redis 令牌桶 KeyResolver（ipKeyResolver @Primary + userKeyResolver 备选）Bean 就绪；但路由未配置 RequestRateLimiter，限流实际未生效（就绪未挂载，如实记录） | config/RateLimiterConfig.java、本文 §3 限流段 |
| 客户端 IP 采信 | 仅当 TCP 直连 ∈ trusted-proxies（默认空列表）才信任 XFF/X-Real-IP；XFF 自右向左 trusted-walk | util/ClientIpUtil.java、本文 §4.2 |
| 异常应答 | GatewayExceptionHandler（@Order(-2)）统一 Result 形状 JSON；503/404/504/500 场景文案固定，不回显内部服务名/堆栈 | handler/GatewayExceptionHandler.java、本文 §5 |
| 代码规模 | src 25 个文件（16 主代码 + 4 资源 + 5 测试），v1 → v2 SHA256 逐字节一致 | inventory/admin-gateway.md |

## 8. 已知缺口与注意点

| 类别 | 事实 |
| --- | --- |
| 限流就绪未挂载 | RequestRateLimiter 未挂载（限流 Bean 就绪但路由未启用）；依赖已引入 spring-data-redis-reactive，KeyResolver 无引用点 |
| CORS 兜底窄 | 仅 http://127.0.0.1:3000 与 http://localhost:3000；生产域名必须 Nacos 覆盖 |
| 白名单归属差异 | AuthFilter 白名单兜底值含 logout/refresh/health/favicon，与 SM4 白名单默认值一致但归属不同配置类（AuthProperties vs SecurityProperties） |
| internal-token 为空的行为 | GatewayMarkerFilter 不注入 X-Internal-Token，下游放行依赖 X-Gateway-Verified 头 |
| /api/auth/check 暴露面 | 不在白名单且网关直连 admin-auth；若 Nacos 路由误配对外可达，匿名流量刷 RocketMQ 审计 |
| SM4 白名单不含登录 | 登录/注册不豁免，必须 SM4 加密（B3-26 整改后默认值已移除 /v3/api-docs、/swagger-ui） |
| 待运行时核实 | Nacos admin-gateway.yaml 真实路由表与 CORS 生效值；生产域名、trusted-proxies、SM4 开关的实际配置 |

## 9. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-21 | 初版（ADV-35，ADV-39 独立验收 PASS WITH NOTES） |
| v1.1 | 2026-11-21 | 新增「技术指标」章节；GlobalFilter 计数修正为 8（源码实数）；清理重复段（ADV-41） |

## 10. 事实源

- docs/agents/v1-admin-docs/inventory/admin-gateway.md（2026-11-21 盘点，主事实源）
- docs/agents/v1-admin-docs/inventory/admin-auth.md、common.md（补充上下文：/check 契约、SecurityProperties/Sm4Util/IpCidr）
- 仓库代码复核：gateway/admin-gateway/src/main/resources/application.yaml、src/main/java/com/aidemo/gateway/filter/ 下 8 个过滤器（GatewayMarkerFilter / Sm4DecryptFilter / HttpMethodWhitelistFilter / SecurityCheckFilter / AuthFilter / GlobalLogFilter / Sm4ResponseEncryptFilter / DownloadSecurityHeaderFilter 源码 order 现读）、config/AuthProperties.java、handler/GatewayExceptionHandler.java
