# 代码审查报告 · 安全维度（common + gateway 主审）

任务：LOCAL-20261122-REVIEW-V1ITERATION
审查者：code_review_reports（主审）/ 实现者：java_developer 等单元（审查者与实现者分离，SPEC-CODE-REVIEW-01）
日期：2026-11-22
规范依据：SPEC-CODE-QUALITY-01/02、SPEC-CODE-REVIEW-01~08
范围：common/src/main/java（49 文件）+ gateway/admin-gateway/src/main/java（22 文件）+ 各服务 application.yaml/bootstrap.yaml
基线：git HEAD 278cea2，main 分支

## 结论摘要

安全核心链路（身份头签名守卫、内部令牌、SM4 传输加密、网关鉴权、XSS/CSRF 防线、可信代理 IP 解析）总体设计扎实：fail-closed 语义贯彻到位、无 setter 防配置源覆盖密钥、路径归一化防白名单绕过、有界缓冲防 OOM。本报告记录 2 项 P2、4 项 P3 发现，无 P0/P1。

## 发现清单

### SEC-01 身份头签名缺少防重放机制（P2 · 既有债务）

- 位置：common/src/main/java/com/aidemo/common/util/ServletRequestUtil.java:139-165（isTrusted 校验）
- 触发条件：攻击者在内网捕获任一携带身份头的请求（网络嗅探、日志泄露、代理记录），在 ±300 秒时间窗内原样重放到任意下游服务端点。
- 现状分析：HMAC-SHA256(subject:ts, internalToken) + 时间窗 ±300s，签名不含请求路径、方法、body 或 nonce，服务端也没有已用签名的缓存去重。同一三元组在窗口内可无限次重放。
- 影响：内网直连攻击者可冒用合法身份执行任意操作（守卫本要防的正是内网直连伪造）。前提是攻击者已能捕获内网流量，属于纵深防御缺口而非直接可利用漏洞。
- 分类：既有债务（v1 b2a3 机制延续，v2 未见补强）。
- 建议：最小改法是签名输入追加请求指纹（method+path）一并签名；更完整方案是网关签发短时 nonce，下游 Redis SETNX 去重。修复后需同步更新签名互通文档与透传链路。

### SEC-02 网关 internal-token 缺少启动强校验，与 common 侧 fail-closed 口径不对齐（P2 · 新增问题）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/AuthFilter.java:81-82（@Value 默认空串）、gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/GatewayMarkerFilter.java:27-31、AuthFilter.java:292-306（signIdentity 空令牌返回空签名）
- 触发条件：部署时漏配 AIDEMO_INTERNAL_TOKEN 环境变量启动网关。
- 现状分析：common 侧 InternalAuthTokenConfig（common/src/main/java/com/aidemo/common/auth/InternalAuthTokenConfig.java:36-48）未配置时打 ERROR 并由守卫 fail-closed 拒绝一切身份头；但 gateway 侧两个 @Value 注入点默认空串、启动时无校验或告警。漏配时网关正常启动，所有下游签名头为空，下游守卫全量 401，故障表现为全站不可用且网关只有 signIdentity 的 WARN，排障定位成本高。
- 影响：可用性风险 + 排障成本；安全方向上 fail-closed 生效（不会放行伪造），故不定 P1。
- 分类：新增问题（v2 多模块化后 gateway 独立装配，未复刻 common 的启动校验）。
- 建议：gateway 增加启动校验组件（@PostConstruct），aidemo.internal-token 为空且未显式关闭内部鉴权时打 ERROR 并拒绝启动（或至少 ERROR 告警），与 InternalAuthTokenConfig 口径一致。

### SEC-03 admin-api 数据源账号名硬编码无占位符（P3 · 既有债务）

- 位置：api/admin-api/src/main/resources/application.yaml:19-22（username: ai_user 明文，password 有占位符）
- 触发条件：环境差异化部署（非本地默认库账号）时需改代码配置文件而非环境变量。
- 影响：配置灵活性差，非安全问题（账号名非凭据）；与同文件 password 占位符口径不一致。
- 分类：既有债务。建议统一为 ${DB_USERNAME:ai_user}。

### SEC-04 servlet 日志工具混用 java.util.logging（P3 · 既有债务）

- 位置：common/src/main/java/com/aidemo/common/util/ServletRequestUtil.java:18,101,117,142（java.util.logging.Logger）
- 触发条件：JUL 输出不经 logback 配置管理，格式与 SLF4J 统一管道不一致，脱敏/采样/告警规则可能漏配。
- 影响：日志治理盲区；鉴权拒绝等安全事件（isTrusted 失败路径）的日志可能不进统一采集。
- 分类：既有债务。建议迁移 SLF4J。

### SEC-05 XSS 双层解码 vs 路径三层解码口径不一致（P3 · 既有债务）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/SecurityCheckFilter.java:331-341（decodeIfNeeded 固定两层）vs AuthFilter.java:386-403（decodePath 循环至无 %XX 最多 3 次）
- 触发条件：三层编码 XSS payload（%25253Cscript%25253E）可在 query/header 检测中漏判。
- 影响：XSS 纵深防线（非主防线）在极端编码深度下绕过；缓冲口径一致无内存问题。
- 分类：既有债务。建议 decodeIfNeeded 改为与 decodePath 相同的循环终止条件。

### SEC-06 限流键 unknown 桶共享（P3 · 边界场景记录）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/config/RateLimiterConfig.java:47-52
- 触发条件：remoteAddress 为 null 且解析不出 IP 的请求（unix socket / 未完成解析），全部落入 unknown 单桶。
- 影响：此类请求共享限流配额可互相挤占；触发面极窄，正常 TCP 请求不受影响。
- 分类：边界记录（保守回退可接受），限流策略收紧时再评估。

## 明确核对通过的项（无发现）

- 身份头剥离：AuthFilter.java:117-143 入口无条件剥离 6 个伪造身份头（含白名单路径），COD-AUTH 身份红线落实。
- /check 契约 fail-closed：AuthFilter.java:201-238 缺 code/缺 userId 一律 401，不再 fail-open。
- 白名单段边界语义：AuthFilter.java:437-464、SecurityCheckFilter.java:170-196 归一化 + 段边界前缀，防 /loginAttack 绕过。
- 路径规范化：多重解码 + 点段/分号参数消除 + 双斜杠/反斜杠拒绝（AuthFilter.java:98-115,386-435）。
- 限流键不读入站身份头（RateLimiterConfig.java:17-30 注释与实现一致）。
- XFF trusted-walk：ClientIpUtil.java:36-63 与 ServletRequestUtil.resolveClientIp 同口径，防 XFF 左端注入伪造。
- SM4 EtM：HMAC-SM3 Encrypt-then-MAC，密钥派生 SM3(key+salt)，与前端 sm-crypto 互通口径在注释钉死。
- 有界缓冲：Sm4DecryptFilter 10MB、SecurityCheckFilter 10MB（XSS 只扫前 64KB 但回放完整 body）、Sm4ResponseEncryptFilter Content-Length 预判 + join limit + 9x 放大阈值防护（B2-B1 修复到位）。
- 审计日志 query 脱敏（GlobalLogFilter.sanitizeQuery SEC-017）与 requestId 截断 64（ServletRequestUtil.java:60,175-182）。
- 密钥防覆盖：SecurityProperties 密钥字段无 setter + afterPropertiesSet 占位值拒绝（防 Nacos 占位密钥覆盖环境变量）。
- gateway reactor.netty 关 DEBUG 防请求头泄露（application.yaml logging 注释）。

## 未读部分与残留风险

- api/data-warehouse、api/data-bi、api/admin-api、api/admin-auth、api/admin-log 五个模块由子审 A/B 独立审查（见 20261122-dw-bi-*.md 与 20261122-admin-*.md），本报告不含其范围。
- ops/.env 真实凭据与 Nacos 远端配置不在本次审查范围（无权限读取远端 Nacos）。
- 静态扫描工具（Sonar/Snyk）本轮未运行：无 SonarQube 绑定与 SNYK_TOKEN，依据 SPEC-SONAR-RULES-01 如实标注 BLOCKED，待部署阶段补跑。
