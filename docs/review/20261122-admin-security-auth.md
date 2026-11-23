# admin-api/admin-auth 认证与权限维度安全审查报告（子审 A2）

| 项目 | 内容 |
|---|---|
| 任务 | LOCAL-20261122-REVIEW-V1ITERATION 子审 A2（admin-api/admin-auth 认证与权限维度） |
| 执行者 | sec_review_admin（code-reviewer 单元，安全维度） |
| 日期 | 2026-11-23 |
| 方法 | 静态代码审查：rg 逐文件全文阅读（行号即真实行号），不启动业务服务，不改业务代码 |
| 规范依据 | docs/standards/backend/exceptions-and-logging.md（04/07）、transactions.md（05/06/07）、memory/notes/mlps-three-roles.md（按 code 关联纪律） |
| 范围 | api/admin-auth 全部 10 文件；admin-api 认证组件（Token/TOTP/验证码/密码/安全配置）；SysUserServiceImpl/SysUserController 登录与账户安全；权限链（ButtonPermissionChecker/RoleMutexPolicy/SysRoleServiceImpl/SysRoleGroupServiceImpl/SysPermissionServiceImpl）；common 安全支撑（JwtService/SecurityProperties/ServletRequestUtil/PasswordValidator） |
| Sonar | 不在本子审范围（Scanner 上传与 Quality Gate 由主审统一执行）；本地 lint 不替代 Sonar，本报告未宣称 Sonar 结果 |

分类口径说明：v1→v2 为整体迁移、无逐 commit diff 基线，本批发现全部按「既有债务」记录；未发现本次迭代新增代码引入的回归点，无误报上报项。

## 1. 结论摘要

| 严重度 | 数量 | 编号 |
|---|---|---|
| P0 | 0 | 无 |
| P1 | 5 | F-01 F-02 F-03 F-04 F-05 |
| P2 | 6 | F-06 F-07 F-08 F-09 F-10 F-11 |
| P3 | 5 | F-12 F-13 F-14 F-15 F-16 |

合计 16 条。总体判断：认证主链（验证码一次性销毁 → 账号 5 次锁定 → IP 限速 → 口令/TOTP 两步 → JWT HS512 → Redis 权限快照 → 黑名单/吊销）设计完整，未发现可直接远程利用的 P0；主要风险集中在两处：refresh token 轮换的并发语义（F-01），以及三权互斥矩阵在新增用户/批量导入/角色组路径上的绕过面（F-04/F-05，叠加 F-06 TOCTOU）。

扫描证据编号对照：scan-01 的候选 F-1→F-01、F-2→F-13/F-15、F-3/F-4→F-12、F-5→F-10；scan-02 初步观察 F-01/F-02/F-03/F-17/F-19/F-20→F-01/F-02/F-03/F-11/F-14/F-15 关联。

## 2. 发现清单

### F-01 Refresh Token 轮换存在并发重放窗口（P1，既有债务）

- 位置：api/admin-auth/src/main/java/com/aidemo/api/auth/service/AuthService.java:236-279（L233 注释宣称 getAndDelete 语义，L236-237 实为普通 GET）
- 触发：攻击者或网络重放将同一 refreshToken 并发提交 /api/auth/refresh；两请求同时通过 L242 的存在性检查后各自走完轮换（L272-279），产生两套并行有效的新 Access/Refresh Token。
- 影响：被泄露的 refresh token 可被复用换出多套并行会话；轮换路径不登记 session:reg（enforceSessionLimit 仅在登录路径 TokenService.java:106 调用），会话上限对轮换出的 token 不生效；索引 auth:refresh-ids 双写属幂等集合，但双 token 超出用户预期会话数。
- 分类：既有债务（注释已声明设计意图，实现未达成）。
- 建议：轮换改 Lua 原子「GET+DEL 占位」或 SET NX 消费标记（仅首个请求继续）；轮换路径同步登记 session:reg 并受 maxSessionsPerUser 约束。

### F-02 账号锁定文案形成账号枚举通道（P1，既有债务）

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysUserServiceImpl.java:305-316
- 触发：任一第三方对存在账号提交登录（无需知道密码），账号连续失败 5 次后进入锁定分支，响应「账号已被锁定，请N分钟后重试」；不存在账号同场景返回「用户名或密码错误」。
- 影响：响应差异同时确认账号存在性与锁定状态，并泄漏剩余锁定分钟数（可精确等待解锁窗口续爆）；与同文件 L345-347 的 SEC-002「统一文案消除枚举」声明自相矛盾，锁定提示成了绕过统一文案的旁路。
- 分类：既有债务。
- 建议：锁定分支与密码错误分支统一返回「用户名或密码错误」（剩余时间仅落日志）；如需给合法用户提示，须在通过验证码 + 完整密码校验之后才展示。

### F-03 密码错误不计 IP 失败计数，IP 限速对最常见爆破场景失效（P1，既有债务）

- 位置：SysUserServiceImpl.java:320-326（仅用户不存在分支 L323 调 incrementIpFailCount）、336-347（密码错误分支仅 incrementLoginFailCount）、537-545；阈值与窗口见 L72-77。
- 触发：攻击者已知目标用户名（如 admin），从单 IP 或少量 IP 高频试密码。
- 影响：SEC-027 的 IP 维度限速（20 次/15 分钟）只拦「随机用户名探测」，对「已知用户名爆破密码」完全不生效；单账号 5 次锁 30 分钟虽在，但解锁后可周期续试，分布式多 IP 也无 IP 维度约束。
- 分类：既有债务。
- 建议：密码错误分支同时累加 IP 计数（IP 阈值可放宽如 50 次/15 分钟，降低 NAT 误伤），与账号计数并行。

### F-04 新增用户与批量导入路径绕过角色互斥校验（P1，既有债务）

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/controller/SysUserController.java:303-328（save 无互斥校验）；controller/SysUserImportController.java:52-59 与 service/impl/SysUserImportServiceImpl.java:195-215（导入同样无）；对照 SysUserController.java:561-563（update 有 checkRoleMutexForTargetSet）。
- 触发：持 user:add 的操作人在新增用户时 roleIds 直接同时填 SYS_ADMIN 与 DATA_AUDITOR 的角色 ID（或导入 Excel 同列填两个 ID）。
- 影响：互斥矩阵只在 /update 与角色 assignUsers 生效；创建路径直接让互斥角色共存，三权分立红线被绕过；后续 /update 若不触碰 roleIds（null 语义）则不会触发互斥检查，互斥状态长期留存。
- 分类：既有债务。
- 建议：把 checkRoleMutexForTargetSet 下沉到 SysUserService.register（save 与 import 共用），入参为最终角色全量集合；导入端点同时评估是否纳入 step-up 口径。

### F-05 角色组改绑互斥校验不含用户已持有角色（P1，既有债务）

- 位置：SysUserController.java:564-566（groupChange 仅调 checkGroupGrantedRoles）、578-616（该方法只对组授予角色自身判超管与互斥，L596-614）；对照 roleChange 分支 L553-563 的全量合并判定。
- 触发：用户已直授 SYS_ADMIN，操作人改绑 groupIds 指向含 DATA_AUDITOR 角色的组（或反向）。
- 影响：用户最终权限 = 直授角色 ∪ 组授予角色；校验只看组授予侧，合并集合命中互斥组时不拦截，互斥被角色组路径绕过（与 checkGroupGrantedRoles 注释 L574-575 声称的口径不符）。
- 分类：既有债务。
- 建议：groupChange 分支构造「已持有直授 ∪ 组授予」全量码集合统一调用 findConflictingGroup；或将该校验下沉到 syncUserGroups 与直授路径共用。

### F-06 角色互斥校验与关联写入非原子（TOCTOU）（P2，既有债务）

- 位置：SysRoleServiceImpl.java:358-377（L361 校验 → L364 删旧关联 → L376 批量插入）；SysUserController.java:540-568 与 SysUserServiceImpl.java:708-726（update 链路同构：先查后写无锁）。
- 触发：两个管理员并发改绑同一用户——A 分配 SYS_ADMIN（校验时用户尚无 DATA_AUDITOR），B 同时分配 DATA_AUDITOR（校验时尚无 SYS_ADMIN），两次校验均通过。
- 影响：最终用户同时持有互斥角色，校验与写入之间无版本/锁策略，违反 SPEC-TRANSACTIONS-07（并发冲突需明确版本/锁策略）；数据库层面无互斥约束兜底。
- 分类：既有债务。
- 建议：校验与写入放同一事务并对该用户 sys_user_role 行加 SELECT ... FOR UPDATE，或以 userId 为粒度的 Redis SETNX 串行化互斥敏感操作。

### F-07 超管保护硬编码 ID=1，与按 code 关联纪律冲突（P2，既有债务）

- 位置：SysUserController.java:272（viewer==1L 脱敏豁免）、522（protectSuperAdmin）、554-557（grantsSuperAdmin 按「1」字符串）、601（grantedRoleIds.contains(1L)）；config/AdminSecurityProperties.java:31-32、41（注释写死 SYS_ADMIN id=6 / DATA_AUDITOR id=7）；种子 ops/mysql/init/02-seed-core.sql:63（v2 实际重编号为 1/4/201/202/203）。
- 触发：运行库超管 userId 非 1，或环境间 ID 漂移（memory/notes/mlps-three-roles.md 明确记录 init 基线与远程库 ID 漂移为常态陷阱）。
- 影响：超管保护、脱敏豁免、超管角色分配拦截全部失效或误判；与「关联一律按 role_code/perm_code，不硬编码权限 ID」纪律直接冲突。
- 分类：既有债务（v1 继承）。
- 建议：改为按 role_code=SUPER_ADMIN 运行时解析（查 sys_role 得角色 ID 集与成员集合），或提供 aidemo.security.super-admin-ids 显式配置并在启动时与库内核对。

### F-08 客户端 IP 解析双实现口径漂移（P2，既有债务）

- 位置：api/admin-auth/src/main/java/com/aidemo/api/auth/support/TrustedClientIpResolver.java:29-59 与 config/ClientIpProperties.java:29-34（X-Real-IP 单头取首段，默认列表 loopback+RFC1918）；common/src/main/java/com/aidemo/common/util/ServletRequestUtil.java:160-231 与 ClientIpTrustedProxies.java:21-27（XFF trusted-walk，默认多含 169.254/16）。
- 触发：同一请求在 admin-auth /check 审计与 admin-api 登录限速两处分别解析；K8s 链路本地地址（169.254/16）或 XFF 与 X-Real-IP 并存的代理链。
- 影响：两处可信判定与算法不同，同一连接可能得出不同客户端 IP，审计归属与限速键归属漂移；两份实现长期维护成本翻倍（本次 F-12 的默认 fail-open 也因双份实现而需要两处收敛）。
- 分类：既有债务。
- 建议：admin-auth 收敛到 common ServletRequestUtil.getClientIp 单一实现，TrustedClientIpResolver 退役或薄代理；可信列表统一由 ClientIpTrustedProxies 管理。

### F-09 验证码生成接口无速率限制（P2，既有债务）

- 位置：controller/CaptchaController.java:28-32（网关白名单匿名可达）、service/CaptchaService.java:50-55（无任何 per-IP/全局限速）。
- 触发：匿名脚本高频 GET /api/admin/user/captcha。
- 影响：每请求执行 120x40 PNG 渲染并写一个 120s TTL 的 Redis 键，可被用作 CPU/内存/Redis 键空间耗尽放大器；登录校验侧（一次性销毁）本身无问题。
- 分类：既有债务。
- 建议：per-IP 限速（如 10 张/分钟，Redis INCR+EXPIRE）或网关层对该路径限流。

### F-10 审计消息可用性依赖部署配置，缺省静默丢失（P2，既有债务）

- 位置：api/admin-auth/src/main/java/com/aidemo/api/auth/config/RocketMQConfig.java:23（默认值 localhost:9876）与 L51-52、L70-71（@ConditionalOnProperty 仅判存在性，未配置时 Bean 不创建）；controller/AuthController.java:146-160（rocketMQTemplate 为 null 时 401/403 审计静默不发送）。
- 触发：部署未配置 rocketmq.name-server（或 MQ 故障期间 asyncSend onException 仅 WARN，L156-158）。
- 影响：越权/未登录审计（AUTH_FAILURE）在缺省与故障场景静默丢失，等保审计完整性依赖部署纪律；无补偿/落盘兜底。
- 分类：既有债务。
- 建议：缺省时启动 WARN + 指标暴露（audit-send-failed 计数）；评估本地兜底队列或降级写 Redis Stream。

### F-11 账号失败计数键脏数据触发登录 500（P2，既有债务）

- 位置：SysUserServiceImpl.java:306-308（Integer.parseInt 无容错）；对照同文件 L521-528（checkIpFailLimit 有 try/catch）与 L635-643（verifyProfilePassword 有容错）。
- 触发：login:fail:{hash} 的值被非本服务写入方污染为非数字。
- 影响：NumberFormatException 未捕获 → 登录接口 500；三处同构读取仅此处遗漏，属实现不一致而非设计分歧。
- 分类：既有债务。
- 建议：对齐 checkIpFailLimit 的容错（按 0 处理并删除脏键）。

### F-12 客户端 IP 默认 fail-open，审计与限速键可被内网直连方伪造（P3，既有债务）

- 位置：TrustedClientIpResolver.java:29-40（默认 RFC1918 全放行 + 启动 WARN）；ClientIpProperties.java:21-34（注释明确声明 fail-open 保留兼容）；影响 AuthController.java:169-180 的 401 审计限速键与审计 ip 字段、SysUserController.java:99 的登录限速入参。
- 触发：内网主机直连 8083/admin-api 并伪造 X-Real-IP/XFF。
- 影响：审计 IP 可伪造（审计可信度受损）；限速/锁定键按伪造 IP 分桶可稀释限速（每伪造一个 IP 独立计数）；已有 WARN 声明与生产收敛路径，属配置纪律问题故定 P3。common 侧 ServletRequestUtil 注释明确「结果仅用于审计，不可作为鉴权或限流依据」（L171），但登录限速实际以该值分桶，口径与注释存在张力。
- 分类：既有债务。
- 建议：生产配置显式收敛 trusted-proxies 至网关/Pod 网段（Nacos 已支持）；登录限速键可叠加账号哈希维度降低伪造 IP 稀释效果。

### F-13 刷新通道旁路会话空闲超时（P3，既有债务）

- 位置：AuthService.java:281-284（refresh 成功无条件重置 last-active）；对照 L148-153（validateToken 才执行空闲超时判定）。
- 触发：会话静默超过 30 分钟后，持有效 refresh token 调 /api/auth/refresh。
- 影响：等保 2.0 的会话空闲超时语义被刷新通道旁路——只要 7 天内有过一次刷新，静默期可无限续；与 L85-87 声明的「30 分钟空闲即要求重新登录」意图不符。
- 分类：既有债务（设计灰区，影响为策略语义弱化而非可利用漏洞）。
- 建议：refreshToken 前置 last-active 校验：超时则消费 token 并要求重新登录，与 validateToken 口径一致。

### F-14 TOTP preAuthToken GET→DELETE 非原子（P3，既有债务）

- 位置：service/TotpService.java:94-102（先 GET 后 DELETE）；签发 L84-89（无 IP/UA/会话绑定）。
- 触发：同一 preAuthToken 并发提交 /api/admin/user/login/totp。
- 影响：两请求可同时读到 userId 后双双进入动态码校验（一次性语义在并发下破缺）；因第二步仍需有效动态码且有节流/重放拦截，实际可利用性低，故 P3。
- 分类：既有债务。
- 建议：消费改 Lua「GET+DEL」原子；可选绑定首步登录上下文指纹。

### F-15 多处异常仅记 e.getMessage() 未保留 cause（P3，既有债务）

- 位置：AuthService.java:211-213（空闲超时拉黑失败）、291-294（refreshToken 解析失败）；AuthController.java:161-163（审计发送失败）；TokenService.java:360-363（创建 Refresh Token 失败，且失败后仍返回已生成 token——孤儿 token 无法被按用户索引吊销，与本条同源修复）；对照同文件正确写法 TokenService.java:167、243。
- 触发：任一 Redis/序列化异常。
- 影响：日志无堆栈与 cause 链（NPE 时 message 为 null），违反 SPEC-EXCEPTIONS-AND-LOGGING-07（保留 cause 且记录可诊断上下文）；TokenService 分支额外产生无法吊销的 refresh token。
- 分类：既有债务。
- 建议：统一改为 log.error(msg, e)；TokenService 创建失败分支应中止并抛出，而不是返回未登记的 token。

### F-16 脱敏逻辑三份实现且行为不一致（P3，既有债务）

- 位置：util/PrivacyMask.java:14-35（短手机号返回 ****，无 @ 邮箱返回 ***）；SysUserController.java:282-298（私有 maskPhone/maskEmail：短手机号返回空串，无 @ 邮箱原样返回）；列表脱敏 L222-226 用 PrivacyMask，详情脱敏 L273-275 用私有实现。
- 触发：同一用户手机号/邮箱在列表与详情两个接口返回不同掩码形态。
- 影响：同字段两种脱敏口径（信息泄漏面差异：详情版无 @ 邮箱原样返回），维护成本三份拷贝；等保个人信息最小必要口径漂移。
- 分类：既有债务。
- 建议：统一收敛到 PrivacyMask 单一实现（详情接口复用同方法），删除 SysUserController 私有副本。

## 3. 已核对无问题项（抽样）

- 验证码：一次性别销毁正确（GET 后立即 DEL，L71-73），答案不回传前端；开关默认开启。
- 登录失败键按账号 SHA-256 哈希（L498-507），键空间不泄漏账号清单；INCR+EXPIRE Lua 原子（L84-87）。
- 统一文案：用户不存在/禁用/密码错误均返回「用户名或密码错误」（除 F-02 锁定旁路外）。
- mustChangePwd：登录写快照（TokenService L151-168）、admin-auth 强制拦截（AuthService L437-447 仅放行改密/登出/菜单）、refresh 后保留。
- 菜单兜底默认拒绝（auth.menu-fallback-enabled=false，AuthService L506-538）；/check path 缺失 fail-closed 403（AuthController L96-99）。
- JWT：secret 少于 32 字符拒绝启动（JwtService L48-54）；占位密钥 your-jwt-secret-key 启动阻断（SecurityProperties L147-151）；密钥 setter 屏蔽防 Nacos 占位覆盖。
- 身份头：ServletRequestUtil HMAC 签名 + 300s 窗口，令牌缺失 fail-closed（L114-144）；XFF trusted-walk 语义正确（L185-207）。
- TOTP：种子 20 字节 SecureRandom + SM4 加密落库；绑定防降级（COD-AUTH-02）；节流 5 次/30min 锁 15min + 同窗重放拦截（SADD 判重）；文案不泄漏剩余次数。注：知道口令者可持续触发目标 TOTP 锁定属可接受权衡（per-user 计数即防护目标本身）。
- 吊销链：禁用/删除/改密/登出均 evictPermissionCache + invalidateUserRefreshTokens（SysUserController L365-372、390-394、411-415、694-698）；logout 双 token 注销（SysUserServiceImpl L400-448）。
- 重置密码：系统生成 12 位强随机 + 撞历史重试；明文仅返回值不落日志（L273-274）；响应不携带旧凭据。
- 密码历史：当前 + 最近 5 条 BCrypt 逐一比对（L191-201）；首次改密补记旧哈希。
- 互斥策略：RoleMutexPolicy 按 role_code 大写归一判定（无 ID 硬编码）；畸形配置 fail-fast 阻断启动（L66-87）。
- 会话上限：enforceSessionLimit 裁剪最旧会话，Redis 异常不阻断登录（L217-245）；默认 0=不限制为显式配置门控。

## 4. 未覆盖项与边界声明

- Sonar Scanner 上传、后台分析与 Quality Gate 最终结果：主审统一执行，本报告不含 Sonar 结论。
- 行为验证与渗透复现：本子审为静态审查，未运行服务构造并发重放/TOCTOU 实证；触发条件基于代码路径推演。
- 网关 AuthFilter 与 Spring Cloud Gateway 侧实现：不在本子审范围（另一个子审域）。
- 运行环境 Redis/MQ/Nacos 实际配置核验：需部署环境访问，未执行。
- SysPermissionServiceImpl 全文、SysRoleController/SysMenuController 的按钮权限覆盖面：按主审分工由互斥/权限专项核对，本报告仅覆盖互斥矩阵消费侧。

## 5. 复查要求

- F-01 至 F-05（全部 P1）修复后须同条件静态复扫 + 独立复查（复查者非修复实现者），复查记录交主审归档。
- 修复任务交代码拥有者（java_developer）另建任务包，本子审不改业务代码。
- F-06/F-07 与规范 SPEC-TRANSACTIONS-07、memory mlps-three-roles 纪律直接相关，修复时建议同步评估是否需要 standards-change-proposal（如互斥约束下沉数据库层）。

## 6. 证据索引

- .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/sec/scan-01-scope-and-admin-auth.md
- .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/sec/scan-02-admin-api-auth-components.md
- .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/sec/findings.json（结构化发现，供主审聚合）
- .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/HANDOFF.md（进度交接）
