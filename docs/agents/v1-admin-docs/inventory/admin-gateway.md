# admin-gateway 模块盘点（v2 现状事实）

> 盘点日期：2026-11-21。事实源：「gateway/admin-gateway」（v2 当前代码，22 个文件全部通读）；v1 参考（只读）：C:\\Users\\Administrator\\IdeaProjects4\\ai-demo\\gateway\\admin-gateway。
>
> 本文档只记录代码事实，不做评审结论；文末「与 v1 的差异」小节给出逐文件对比证据。

## 1. 模块职责概述

admin-gateway 是平台唯一 HTTP 边缘入口（Spring Cloud Gateway WebFlux 响应式网关），承担：路由转发、统一鉴权（token 校验转发 admin-auth）、HTTP 方法白名单、CSRF 同源兜底、XSS 内容检测、SM4 双向传输加密、下载安全响应头、限流键解析、访问日志与鉴权失败审计（RocketMQ）、统一异常响应。

启动类：UserGatewayApplication（@EnableDiscoveryClient，扫描 com.aidemo.gateway + com.aidemo.common——依赖 common 的 SecurityProperties/Sm4Util/IpCidr/TimeZones 等）。

关键运行参数（application.yaml）：

| 项 | 值 |
|---|---|
| 服务名 | admin-gateway |
| 端口 | server.port: 8080 |
| 注册发现 | Nacos discovery（NACOS_SERVER_ADDR，默认 localhost:8848），路由目标全部 lb://服务名 走 LoadBalancer |
| 配置来源 | spring.config.import：optional:nacos:admin-gateway.yaml + optional:nacos:nacos-common.yaml；bootstrap.yaml 提供兜底连接信息；refresh-enabled: true |
| Redis | REDIS_HOST/REDIS_PORT（默认 localhost:6379，供限流 KeyResolver 与网关依赖） |
| RocketMQ | rocketmq.name-server 默认 localhost:9876，审计日志投递 |
| 可观测 | actuator 仅暴露 health/info/prometheus；health 只返回总体状态（show-details: never）；依赖含 micrometer-prometheus 与 zipkin(brave) |
| 排除自动配置 | DataSource / MyBatis（网关不连库） |

注意：spring.config.import / bootstrap 均为 optional——Nacos 不可用时以本仓库 application.yaml 兜底启动，路由与 CORS 均有本地兜底值。

## 2. 路由清单（application.yaml 本地兜底，共 7 条）

路由来源：Nacos admin-gateway.yaml 优先（正常加载时覆盖本地），以下为仓库内置兜底；未在代码中配置 default-filters。Nacos 侧真实路由表不进仓库，盘点以本地为准。

| id | 目标服务 | 路径断言 | 过滤器 |
|---|---|---|---|
| admin-api | lb://admin-api | /api/admin/** | 无路由级过滤器（注释明确：生产关闭 springdoc，不为 /v3/api-docs 保留路由） |
| admin-auth | lb://admin-auth | /api/auth/** | 同上 |
| admin-log | lb://admin-log | /api/log/** | 同上 |
| monitor-service | lb://monitor-service | /api/monitor/** | 同上 |
| data-bi | lb://data-bi | /api/bi/** | 同上 |
| data-warehouse | lb://data-warehouse | /api/warehouse/** | 同上 |
| terminal-monitoring | lb://terminal-monitoring | /api/terminal-monitoring/** | 同上（注释：terminal-service 路由已随服务下线删除） |

所有路由 URI 均为 lb:// 前缀（服务发现负载均衡），全部只有 Path 断言，无权重/Header/Method 等其他断言，无 per-route filter。

## 3. 全局过滤器链（执行顺序按 order 从小到大）

网关共 9 个 GlobalFilter + 1 个异常处理器。执行顺序（HIGHEST_PRECEDENCE 为 -2147483648）：

| 顺序 | 过滤器 | 职责摘要 |
|---|---|---|
| HIGHEST_PRECEDENCE（最先） | GatewayMarkerFilter | 剥离入站 X-Gateway-Verified / X-Internal-Token，注入 X-Gateway-Verified: 1 与（若配置）X-Internal-Token（aidemo.internal-token），供下游 InternalAuthFilter 判定流量来源 |
| HIGHEST_PRECEDENCE（并列最先） | Sm4DecryptFilter | 上行 SM4 解密：POST/PUT 一律处理，DELETE/PATCH 带 body 或 chunked 时处理；强制加密开关 aidemo.security.require-sm4-encryption（白名单 aidemo.security.sm4-whitelist-paths，默认豁免 logout/refresh/health/check/favicon，登录不豁免） |
| +1 | HttpMethodWhitelistFilter | HTTP 方法白名单 aidemo.security.allowed-methods，默认 GET/POST/HEAD/OPTIONS，否则 405+Allow 头 |
| +2 | SecurityCheckFilter | CSRF 同源兜底（写方法校验 Origin/Referer 与 Host 主机名，忽略端口；Origin: null 默认拒绝，gateway.security-check.allow-null-origin 可放行）+ XSS 检测（query/头/body，body 扫前 64KB、聚合上限 10MB）；BI 路径 body 跳过（gateway.security-check.bypass-paths） |
| +3 | AuthFilter | 核心：鉴权 + 身份头签发（详见 3.1） |
| +4 | GlobalLogFilter | 全量访问日志（doFinally，含 error 信号）；跳过 OPTIONS 与 /actuator；query 脱敏 |
| +4 | Sm4ResponseEncryptFilter | 下行 SM4 响应加密（开关 aidemo.security.sm4-response-encryption 默认关；/api/** JSON/text-plain，SSE/二进制/空体/超限 64MB 跳过；豁免路径 sm4-response-encrypt-exclude-paths 默认 /api/warehouse/publish-api/open） |
| -200 | DownloadSecurityHeaderFilter | 所有响应加 X-Content-Type-Options: nosniff；下载类 Content-Type 补 Content-Disposition: attachment 与 Content-Security-Policy: sandbox |

限流：RateLimiterConfig 提供 Redis 令牌桶 KeyResolver（ipKeyResolver @Primary：认证请求按 AuthFilter 校验后写入的 exchange 属性 aidemo.gateway.authUserId 作 user:<id> 键，未认证回退 ClientIpUtil 真实 IP；userKeyResolver 备选）。但 application.yaml 路由未配置 RequestRateLimiter / RedisRateLimiter filter，当前限流实际未生效（KeyResolver Bean 在仓库内也无引用点，依赖已引入 spring-data-redis-reactive，属「就绪未挂载」状态）。

### 3.1 鉴权链与白名单（AuthFilter 细节）

流程：路径规范化防御（多重解码还原最多 3 次；点段/双斜杠/反斜杠/分号路径参数一律 400 拒绝）→ 无条件剥离 6 个身份头（X-Operator-Id / X-User-Id / X-User-Sig / X-User-Ts / X-Operator-Name / X-Username）→ 白名单放行或进入鉴权。

白名单（AuthProperties，prefix gateway.auth，Nacos 可热更新，代码兜底值）：/api/admin/user/login、/api/admin/user/logout、/api/admin/user/captcha、/api/auth/health、/api/auth/refresh、/favicon.ico。注释明确：/api/auth/check 不进白名单（网关经服务发现直连 admin-auth，不走路由；开放会被匿名刷 RocketMQ 审计）。

鉴权流程（非白名单）：

1. 提取 Authorization Bearer token（缺失/空 → 401「未登录或token已过期」+ AUTH_FAILURE 审计）。
2. POST lb://admin-auth/api/auth/check，body {path, method}；请求头带 Bearer token、X-Internal-Token、X-Gateway-Verified:1、透传 X-Real-IP 与 X-Request-Id；WebClient 连接超时 3s / 响应超时 5s。
3. lb 解析失败（无实例）兜底直连 authServiceUrl（默认 http://localhost:8084，与 admin-auth 端口一致）；超时类错误不再兜底，直接 503。
4. 应答 fail-closed：缺 code 字段或缺 userId 一律 401；code=200 回写身份头；403/503 特判透传；其余 code 一律 401。
5. 鉴权通过后写入（覆盖已剥离的伪造头）：X-Operator-Id / X-User-Id（=userId）、X-Operator-Name / X-Username（=username）、X-User-Ts（秒级时间戳）、X-User-Sig（HMAC-SHA256(userId+":"+ts, internalToken)，internalToken 为空则签名为空串）。下游凭 X-User-Sig 验证身份头确由网关签发（ServletRequestUtil.getOperatorId）。
6. 同步写 exchange 属性 aidemo.gateway.authUserId（限流键唯一可信身份来源）。

客户端 IP 解析（ClientIpUtil，限流键与审计共用）：仅当 TCP 直连地址命中 gateway.auth.trusted-proxies（默认空列表，支持精确 IP 与 IPv4 CIDR，复用 common IpCidr）才信任 XFF/X-Real-IP；XFF 自右向左 trusted-walk 取第一个不可信跳点，否则一律 TCP remoteAddress。结果仅用于限流键与审计展示，不作为鉴权依据。

审计：AuthFilter 鉴权失败（401/403/503）与 GlobalLogFilter 全量访问日志，统一经 AuditLogSender 异步投 RocketMQ topic access-audit-log；发送失败入有界内存队列（10000 条）每 5s 重试，单条最多 5 次、队列满或超限丢弃并按分钟告警；消息带 UUID messageId 供消费端幂等去重。401 审计在 admin-auth 侧另有 ip+path 每分钟 1 条的 Redis SETNX 限速。

跨域（CORS）：SCG 原生 globalcors 唯一机制（自定义 CorsFilter 已删除），本地兜底配置 allowedOriginPatterns 仅 http://127.0.0.1:3000 与 http://localhost:3000，allowedMethods "*"、allowedHeaders "*"、allowCredentials true、maxAge 3600；exposedHeaders 强制暴露 Authorization/Content-Type/Content-Disposition/X-Encrypt-Type（前端靠后者识别 SM4 加密响应）。Nacos 加载成功时以 Nacos 配置为准。

## 4. 异常处理与统一响应格式

GatewayExceptionHandler（@Order(-2) 接管全部未捕获异常），输出 Result 形状 JSON：{"code":N,"message":"...","data":null}，Content-Type 显式 charset=UTF-8：

| 场景 | 状态码 | 文案 |
|---|---|---|
| LB 无实例（No servers available / Unable to find instance） | 503 | 服务暂时不可用，请稍后重试 |
| 路由不存在（NotFoundException） | 404 | 请求的资源不存在 |
| 超时 | 504 | 服务响应超时，请稍后重试 |
| 连接失败（refused/reset） | 503 | 服务暂时不可用，请稍后重试 |
| ResponseStatusException | 按状态映射（401/403/404/405 有准确文案） | 401=未登录或登录已过期…、403=没有访问权限、404=请求的资源不存在、405=请求方法不支持 |
| 其余未预期异常 | 500 | 系统繁忙，请稍后重试 |

完整异常细节只进网关日志，不回显内部服务名/堆栈（渗透测试整改项）。

各过滤器短路响应同风格（手写 JSON，ObjectMapper 序列化防注入）：AuthFilter 401/403/400/503 用 {code,message} 两字段；SecurityCheckFilter 403 带 {code,message,data:null,timestamp}（ISO 时间，Asia/Shanghai）；Sm4DecryptFilter / HttpMethodWhitelistFilter 用三字段含 data:null；Sm4 解密失败统一 400「数据校验失败，请刷新页面后重试」（细节不外露）。下游正常业务响应走 common 的 Result 包装，网关不做二次包装。

## 5. 与 admin-auth 的分工（从代码判断）

网关只做「校验转发」，不签发 token：

- AuthFilter 不解析/校验 JWT 内容，把 Bearer token 原样转发给 admin-auth POST /api/auth/check（body 带 path+method），由 admin-auth 完成验签（authService.validateToken）与路径权限判定（checkPermission，path 缺失时 admin-auth 侧也 fail-closed 403）。
- 登录/签发在 admin-api 侧完成（白名单放行 /api/admin/user/login），网关不参与 token 生成；refresh 在 admin-auth POST /api/auth/refresh（白名单放行，网关不校验 refresh token）。
- 网关对鉴权结果做 fail-closed 契约校验（缺 code/缺 userId 视为失败）并负责把可信身份回写为内部头 + 签名。
- admin-auth /check 侧：仅接受 Authorization 头（不接受 body 传 token）；401/403 自身也投 access-audit-log（401 有 ip+path 每分钟 1 条限速）；对网关透传的 X-Real-IP 只在 TCP 对端属于其 aidemo.security.client-ip.trusted-proxies（默认 loopback+RFC1918）时采信。
- /check 为网关发起的服务间调用（携带 X-Internal-Token + X-Gateway-Verified）；/api/auth/check 不在鉴权白名单，前端直接访问会被 AuthFilter 拦截要求 token，正常前端流量经 /api/auth/** 路由仅触达 health/refresh。

## 6. 与 v1 的差异

结论：src 目录 25 个文件（16 主代码 + 4 资源 + 5 测试）与 v1 逐字节一致（SHA256 全部相同），v2 未做任何源码级改造，属原样迁移；pom.xml 仅 GAV 坐标变化。

逐文件对比证据（Get-FileHash SHA256，2026-11-21 实测）：

| 文件 | 对比结果 |
|---|---|
| src 下全部 25 个文件（含 application.yaml / bootstrap.yaml / logback-spring.xml、16 个 Java 主代码、5 个测试） | v1 == v2（哈希一致） |
| pom.xml | 仅坐标差异：groupId com→ai.demo、parent/artifact 版本 0.0.1-SNAPSHOT→1.0-SNAPSHOT、新增 relativePath ../pom.xml、common 依赖坐标随之改 ai.demo:common；依赖清单与构建插件完全一致 |

关于文档依赖关闭的线索（application.yaml 注释，两侧同文）：生产已关闭 springdoc，不为 /v3/api-docs 保留路由（admin-api 路由注释明确）；SM4 白名单默认值（common SecurityProperties）也已移除 /v3/api-docs、/swagger-ui（B3-26 整改）。

其他事实（非差异，盘点中发现）：

- start-gateway.bat 仍硬编码指向 v1 路径 C:\\Users\\Administrator\\IdeaProjects4\\ai-demo\\gateway\\admin-gateway 与 jar 名 admin-gateway-0.0.1-SNAPSHOT.jar，与 v2 的 1.0-SNAPSHOT 不符，为迁移遗留痕迹。
- git 历史仅 1 个提交（6e67938「V2 微服务化：迁移…」）触及本模块，工作区当前无未提交改动。
- 疑似遗留/待确认点（仅事实陈述，不展开方案）：① RequestRateLimiter 未挂载（限流 Bean 就绪但路由未启用）；② CORS 兜底仅本机 3000 端口，生产域名需 Nacos 覆盖；③ AuthFilter 白名单兜底值含 logout/refresh/health/favicon，与 SM4 白名单默认值一致但归属不同配置类；④ aidemo.internal-token 默认空串时 GatewayMarkerFilter 不注入 X-Internal-Token（此时下游 InternalAuthFilter 需要 X-Gateway-Verified 头才能放行）。
