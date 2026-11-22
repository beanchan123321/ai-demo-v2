# ai-demo-v2 管理端基础模块 产品与需求文档
 
 > 版本：draft-0.1 · 编写日期：2026-11-21 · 适用版本：v2（多模块微服务形态，ADV-13 迁移后现状）
> 版本：v1.0 · 文档性质：v1 平移代码补齐的产品视角文档；已通过独立验收（PASS WITH NOTES，2026-11-21，详见 docs/agents/v1-admin-docs/acceptance.md）。
 
 ## 1. 文档说明
 
 | 项 | 说明 |
 | --- | --- |
 | 背景 | ai-demo-v2 的 admin 基础模块（admin-api / admin-auth / admin-log / admin-gateway / common）由 v1 平移而来，代码具备完整管理端能力，但缺少产品/需求层面的文档。本文按代码盘点补齐：功能域清单、用户故事、页面-接口映射、非功能需求与已知缺口。 |
 | 适用范围 | 管理端 Web（经 admin-gateway 唯一入口访问的 4 个后端服务）。monitor / BI / 终端监控等其余路由仅在网关层面体现，本文不展开。 |
 | 事实源口径 | 以 2026-11-21 完成的代码盘点为唯一依据（见文末「事实源」）；文中所有行为、参数、阈值均可回溯至盘点文件。数据表口径另对照 docs/architecture/data/DICTIONARY.md（admin 平台库 17 张 sys_* 表）。代码与本文冲突时以代码为准，本文应随后修订。 |
 | 端点规模 | admin-api 79 个端点（13 Controller）、admin-auth 3 个端点（其中 /check 为网关内部专用）、admin-log 10 个端点（3 Controller）、网关 0 个对外 REST 端点（9 个全局过滤器）。 |
 | 阅读对象 | 产品经理、前端开发、验收测试；技术细节只保留到能支撑需求理解与验收标准制定的深度。 |
 
 ## 2. 用户与角色
 
 系统采用 RBAC（用户-角色/角色组-菜单/权限点），角色与权限点均可在管理端自维护。以下角色定位由权限点体系、角色互斥矩阵与功能分布推断，具体命名以种子数据为准（种子含 11 个角色、226 个权限点）：
 
 | 角色 | 定位与推断依据 | 典型操作 |
 | --- | --- | --- |
 | 超级管理员 | roleId=1；sys_user.id=1 有专门超管保护：仅超管本人可改（id=1 不可删、不可禁）；含超管角色的角色组仅超管本人可授予（RoleMutexPolicy） | 全部管理端功能，含高危操作 |
 | 系统管理员（SYS_ADMIN） | 默认互斥矩阵另一方；持有用户/角色/菜单/权限点/部门/配置等管理权限点 | 用户全生命周期、授权、配置 |
 | 数据审计员（DATA_AUDITOR） | 默认互斥矩阵与 SYS_ADMIN 互斥；对应日志与审计域端点（操作/异常/访问审计查询、导出、死信重放、哈希链校验） | 日志查询导出、审计链校验、死信重放 |
 | 安全审计员（等保审计岗） | 对应 admin_audit_log 哈希链与 /api/log/audit-logs/verify 等保 2.0 三级安全审计能力；与数据审计员职责重叠，为等保场景细分 | 审计链手工校验、审计日志检索 |
 | 部门管理员 | sys_role / sys_role_group 均带 dept_id 归属单位；角色组定位「部门维度角色集合」 | 部门内用户/角色维护（授权范围受 dept 维度约束） |
 | 普通登录用户 | 无管理权限点；仅自助功能（个人信息、改密、TOTP、皮肤、消息、新人引导）+ permit 放行清单内的公共查询 | 自助操作 |
 
 补充说明：
 
 - 三权分立体现为配置化互斥组 aidemo.security.role-mutex-groups（默认 SYS_ADMIN ↔ DATA_AUDITOR）：同一用户不能同时持有互斥角色；改绑时对目标角色全量集合（含角色组授予的角色）校验。
 - 角色组当前在数据库字典标注「未启用」（sys_user_role_group 0 行），但功能代码完整可用。
 - 高危操作（删除、重置密码、角色改码、角色改绑等）叠加 TOTP step-up 二次确认与操作审计。
 
 ## 3. 功能域清单
 
 ### 3.1 认证与会话
 
 覆盖：登录、验证码、TOTP 双因素、双 Token 会话、强制改密、登出、休眠账号禁用。
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 图形验证码 | GET /captcha 生成 key+图片，Redis 120s 一次性消费 | 1 | 白名单免登录 |
 | 用户登录 | 验证码 → BCrypt 验密 → 账号锁定 → IP 限速 → 签发双 Token + 权限快照 | 1 | 白名单；SM4 上行加密不豁免 |
 | TOTP 双因素第二步 | 已启用 TOTP 的账号首步返回 preAuthToken，第二步携动态码换正式 Token | 1 | 一次性 preAuthToken |
 | TOTP 自助绑定/启停 | 绑定（otpauth 二维码 URI）→ 校验动态码启用；停用需当前动态码；已启用禁重绑 | 3 | 密钥 SM4 加密落库 |
 | Token 刷新 | POST /api/auth/refresh：旧 Refresh 换新 Access+Refresh，旧 Refresh 立即作废（单次使用轮换） | 1 | 白名单；admin-auth 实现 |
 | 登出 | Access Token 拉黑（剩余 TTL）+ 吊销全部 Refresh Token + 清权限快照 | 1 | 白名单 |
 | 会话校验 | 网关每请求调 admin-auth /check：验签 + 黑名单 + 权限快照 + 空闲超时（默认 30 分钟滑动） | 1（内部） | fail-closed |
 | 强制改密拦截 | mustChangePwd 未改密前仅放行 logout / menu/current / user/password，其余 403 | — | 后端强制，前端守卫仅辅助 |
 | 休眠账号禁用 | 每日 03:40 定时任务扫超 90 天未登录的启用账号，批量禁用+吊销会话；开关默认关 | — | ClusterJobLock 集群互斥 |
 
 关键业务规则：
 
 - 密码有效期 90 天：新账号、管理员重置密码、超 90 天未改密 → 下次登录 mustChangePwd=true。
 - 防爆破：同账号连续失败 5 次锁 30 分钟（Lua 原子 INCR+TTL）；同 IP 15 分钟 20 次（用户不存在也计数，防键空间探测）。
 - 并发会话上限：session:reg:{userId} ZSet 裁剪最旧会话（SEC-014；默认 0=不限制，可配置）。
 - Token：Access JWT HS512（默认 24h，测试配置 4h）；Refresh UUID 7 天单次轮换，泄露不可长期重放；权限快照 TTL 7 天随活跃滑动续期。
 
 ### 3.2 用户管理
 
 覆盖：查询、增删改、启停、导入导出、重置密码、个人资料与自助改密、新人引导、外观偏好。
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 用户分页查询 | 用户名/状态/部门筛选；列表脱敏手机号/邮箱；回填 roleIds/groupIds | 1 | 需登录（api_path 前缀授权） |
 | 用户详情 | 非本人且非超管强制脱敏联系方式 | 1 | 按钮码 user:view |
 | 新增用户 | 密码复杂度校验 + BCrypt(10) 落库；绑定角色/角色组另需 step-up | 1 | user:add |
 | 更新用户 | 超管保护；改状态叠加 user:status；角色/角色组改绑需 role:assign-user + 互斥矩阵 + step-up；变更后失效权限快照 | 1 | user:edit 按变更叠加 |
 | 删除/批量删除 | 逻辑删 + 级联清角色/角色组关联 + 会话吊销；拒绝操作超管 | 2 | user:delete + step-up |
 | 启用/禁用 | 禁用即清权限快照 + 吊销 Refresh Token | 1 | user:status |
 | 重置密码 | 后端生成强随机密码，明文仅本次响应返回一次；成功吊销目标会话 | 1 | user:reset-password + step-up + 超管保护 |
 | 用户导出 | xlsx（勾选或按筛选全量），EasyExcel | 1 | user:export |
 | 用户导入 | 模板下载 + Excel 批量导入（必填/批内唯一/格式校验；密码列留空=默认密码） | 2 | user:add |
 | 个人资料 | 查询/修改本人资料；改前需先调 verify-password 校验登录密码（成功写 5 分钟编辑凭据） | 3 | 自助 |
 | 自助改密 | 旧密码校验 + 复杂度校验 + 防撞最近 5 条历史；成功吊销全部会话 | 1 | 仅本人 |
 | 新人引导 | 状态查询 + 完成标记（guide_completed_time） | 2 | permit 清单放行 |
 | 外观偏好 | 皮肤 upsert（national-green/ocean-blue/dark 正则白名单），无记录回落 national-green | 2 | self-scoped |
 
 关键业务规则：
 
 - 密码复杂度：≥8 位含大小写/数字/特殊字符，≤128（PasswordValidator，等保三级）。
 - 导入导出均走 EasyExcel；导出敏感列与操作日志参数统一脱敏。
 - 遗留端点 POST /api/admin/user/vo（未脱敏详情）全仓无调用方，建议前端不使用（见 §7）。
 
 ### 3.3 角色与角色组
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 角色查询 | 分页（角色名/单位）、详情（含关联统计）、全量列表（下拉） | 4 | — |
 | 角色维护 | 新增（roleCode 查重+唯一索引兜底）、更新（内置角色禁改 roleCode，非内置改码需 step-up）、逻辑删 | 3 | role:add/edit/delete |
 | 角色菜单授权 | 查询已配菜单 ID + 全量覆盖 sys_role_menu | 2 | role:assign-menu；触发权限快照刷新 |
 | 角色权限授权 | 查询已配权限点 ID（字符串化防 JS 精度丢失）+ 全量覆盖 sys_role_permission | 2 | role:assign-permission |
 | 角色成员分配 | 查询已分配用户（读侧与写同码收紧）+ 全量覆盖 sys_user_role | 2 | role:assign-user；越权+互斥+step-up |
 | 角色组查询 | 分页（关键字+单位）、详情（组内角色/单位/关联用户数）、全量列表 | 4 | — |
 | 角色组维护 | 新增/更新（全量覆盖组内角色）/删除/批量删除 | 4 | role-group:add/edit/delete |
 
 关键业务规则：
 
 - 角色互斥（SEC-011）：默认 SYS_ADMIN↔DATA_AUDITOR；改绑用户角色/角色组时对目标角色全量集合（含组授予）校验；含超管角色（roleId=1）的组仅超管本人可授。
 - roleCode 是互斥矩阵与网关 api_path 授权的关联键：内置角色禁改、非内置改码强制 step-up。
 - 授权分配采用全量覆盖语义（每次提交完整集合），前端需按「提交前完整勾选」交互设计。
 
 ### 3.4 菜单与权限点
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 菜单树查询 | 全量菜单树（RedisCache menuTree，TTL 5 分钟，写操作全清） | 1 | 需登录 |
 | 当前用户菜单 | 按用户角色（直授+组授予）过滤，驱动前端动态路由 | 1 | permit 清单放行 |
 | 菜单维护 | 全量平铺列表、按 ID 详情、新增、更新、删除（有子菜单先拒） | 5 | menu:add/edit/delete（删除需 step-up） |
 | 权限点查询 | 分页（类型/菜单）、全量列表、按菜单查、按 ID 详情 | 4 | — |
 | 权限点维护 | 新增/更新/删除 | 3 | permission:add/edit/delete |
 
 关键业务规则：
 
 - 权限点双形态：perm_code 供服务内按钮级二次校验（ButtonPermissionChecker 读 Redis 快照）；api_path 供网关路径授权（支持 METHOD:/path 限定与 Ant 通配）。
 - 菜单树写操作与角色菜单分配均 @CacheEvict 全清，5 分钟内生效。
 - 路径授权默认拒绝：permit 清单（Nacos 可覆盖）→ 登录自助接口 → apiPaths 主鉴权；菜单兜底开关默认关闭（等保 B2-A4），命中仅 WARN 提示 api_path 缺口。
 
 ### 3.5 部门管理
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 部门树 | 自关联树（parent_id=0 顶级），Map 结构 VO | 1 | permit 清单放行 tree/list |
 | 部门列表 | 名称/状态筛选 | 1 | — |
 | 部门详情/维护 | 按 ID 详情、新增（杜绝 deleted 字段注入）、更新、逻辑删 | 4 | dept:add/edit/delete |
 | 部门导入 | 模板下载 + Excel 批量导入 | 2 | dept:add |
 
 ### 3.6 系统配置
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 公开配置读取 | GET /config/public：登录页与「关于」弹窗消费（系统名称/版本/版权/Logo + 构建信息） | 1 | 白名单免登录 |
 | 管理端全量配置 | 含非公开键 | 1 | 需登录 |
 | 批量保存 | 键白名单 system.name/version/copyright/logo；Logo 限图片 data URI/URL；文本 ≤500 字 | 1 | sys-config:edit |
 
 ### 3.7 站内消息
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 我的消息分页 | readFlag/msgType/refType 筛选；排除重启类重启确认过期消息、未过期过滤 | 1 | 自助（X-User-Id） |
 | 未读数 | 角标统计 | 1 | 自助 |
 | 已读管理 | 单条已读（仅本人）/全部已读 | 2 | 自助 |
 | 删除/清空 | 勾选或单条删除；清空全部 | 2 | sys-message:delete / clear |
 
 关键业务规则：
 
 - 消息来源：RocketMQ topic sys-message-event（监控告警等）→ dedup_key 幂等（ALARM:*/ALERT:*/RESTART:*/ALARM_BATCH:*）→ 20ms/64 条微批落 sys_message。
 - 重启确认按钮依赖 expire_time/event_id：过期消息不再显示重启入口。
 - 盘点标注：消费链路（SysMessageEventConsumer）在 admin-api 内，站内消息发送侧（monitor-service）不在本批盘点范围。
 
 ### 3.8 日志与审计
 
 覆盖：操作日志、异常日志、访问审计、等保哈希链、死信管理。数据落在独立日志库 sys_user_log（6 张表）。
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 操作日志查询 | 分页（module/operatorName/status/时间/keyword）+ 详情（大字段） | 2 | 需网关鉴权 |
 | 操作日志导出 | xlsx 流式导出，单次 ≤10000 条，keyset 分批 500，公式注入中和 | 1 | 带审计注解 |
 | 异常日志查询 | 分页（含 exceptionType）+ 详情（stack_trace） | 2 | — |
 | 访问审计查询 | 分页（username/accessUri/keyword/时间）+ 详情（前端暂无详情弹窗） | 2 | 含 401/403 鉴权失败 |
 | 审计哈希链查询 | 分页查询 admin_audit_log（username/action） | 1 | 等保三级安全审计 |
 | 审计链校验 | 手工触发完整性校验，失败返回断链定位；每日 03:10 自动巡检 | 1 | 哈希链防篡改 |
 | 死信重放 | log_dead_letter 待重放记录重投原主题；权限编码 log:deadletter:replay 或运维白名单（默认 admin），fail-closed | 1 | 双层校验 |
 
 关键业务规则：
 
 - 日志写入为异步 MQ 链路：@OperationLog 切面/网关访问日志/鉴权失败审计 → RocketMQ → admin-log 批量消费落库（messageId 幂等，maxReconsume 3 次后落死信表+HIGH 告警）。
 - 安全关键模块（用户/角色/角色组/权限/菜单/部门管理及 login/logout）的非查询操作同步写哈希链（SHA-256 前向链，2026-11-15 起 v2 长度前缀格式，verify 双格式兼容）。
 - 查询接口不加 @OperationLog（防「查日志产生日志」自反馈放大哈希链争抢）；导出例外。
 - 保留策略：三张流水表默认保留 200 天（等保 >6 个月），每日 03:30 分批清理（每批 2000，单表单次上限 50 万）；哈希链表与死信表不清理。
 - 分页钳制：流水分页 pageNum≤2000、pageSize≤200（DTO 层）/≤500（SQL 层）；审计链分页 pageSize 1–200。
 
 ### 3.9 平台接入安全（网关与公共层）
 
 覆盖：统一入口、传输加密、身份头签名、内部鉴权、HTTP 方法白名单、CSRF/XSS 防护。
 
 | 功能点 | 说明 | 涉及端点 | 备注 |
 | --- | --- | --- | --- |
 | 统一路由 | 7 条路由（admin-api / admin-auth / admin-log / monitor / BI / warehouse / terminal-monitoring），lb:// 负载均衡 | — | 本仓库为兜底值，Nacos 优先 |
 | 鉴权链 | 路径规范化防御（多重解码+点段/分号拒绝）→ 剥离 6 个外部身份头 → 白名单 → admin-auth /check → fail-closed 契约校验 → 回写签名身份头 | — | 超时 503 不误杀登录态 |
 | 白名单 | login / logout / captcha / auth:health / auth:refresh / favicon.ico | — | /check 不在白名单 |
 | SM4 传输加密 | 上行 POST/PUT/带 body 的 DELETE/PATCH 强制解密；下行响应加密默认关；白名单默认豁免 logout/refresh/health/check/favicon，登录不豁免 | — | 国密 SM4/CBC+随机 IV，可选 HMAC-SM3 Encrypt-then-MAC |
 | 身份头签名 | X-Operator-Id / X-User-Id / X-Operator-Name / X-Username + X-User-Ts + X-User-Sig（HMAC-SHA256(userId:ts, internalToken)）；下游校验签名+时间窗 | — | 防内网直连伪造 |
 | 内部鉴权 | Servlet 服务校验 X-Internal-Token（定长比较）或 allow-path-prefixes（默认 /actuator,/error）；未配令牌全拒（fail-closed） | — | enabled=false 仅本地调试 |
 | HTTP 方法白名单 | 默认 GET/POST/HEAD/OPTIONS，其余 405 | — | — |
 | CSRF 同源兜底 | 写方法校验 Origin/Referer 与 Host 主机名（忽略端口）；Origin: null 默认拒绝 | — | 可配置放行 |
 | XSS 检测 | query/头/body 扫描（body 前 64KB，聚合上限 10MB） | — | BI 路径可配置跳过 |
 | 下载安全头 | nosniff 全响应；下载类补 attachment 与 CSP sandbox | — | — |
 | 密钥管理 | JWT_SECRET / SM4_KEY 仅环境变量注入（≥32 字符），SecurityProperties 无 setter 防 Nacos 占位覆盖；拒绝公开占位值 | — | 不落库不进配置中心 |
 
 ## 4. 用户故事与验收要点
 
 以下 13 个故事覆盖核心旅程；验收标准以盘点中的实际行为为准（Given/When/Then）。
 
 ### US-01 用户登录（含防爆破）
 - 作为管理员，我要用账号密码+验证码登录系统。
 - Given 未锁定的启用账号与正确密码；When 提交登录（验证码正确）；Then 返回双 Token 与权限快照能力（菜单/权限点/API 路径），登录时间/IP 更新。
 - Given 账号连续失败 5 次；When 再次尝试（即使密码正确）；Then 返回锁定提示，30 分钟内均被拒绝。
 - Given 同一 IP 15 分钟内发起 20 次失败（含用户名不存在的尝试）；When 第 21 次；Then 被 IP 限速拒绝。
 
 ### US-02 启用 TOTP 的登录
 - 作为已绑定 TOTP 的管理员，我要在登录时完成动态码二次验证。
 - Given 账号 totp_enabled=1；When 首步密码+验证码通过；Then 返回 preAuthToken 而非正式 Token。
 - When 携 preAuthToken+正确动态码调用 login/totp；Then 正式签发双 Token。
 - When 动态码错误；Then 拒绝且 preAuthToken 不被复用签发。
 
 ### US-03 超期强制改密
 - 作为超 90 天未改密的用户，我要被引导完成改密后才能正常使用系统。
 - Given 权限快照 mustChangePwd=true；When 访问任意业务接口；Then 403（后端强制拦截）。
 - When 仅访问 logout、menu/current、user/password；Then 放行。
 - When 提交新密码（复杂度达标且不与最近 5 条历史重复）；Then 改密成功且全部旧会话吊销，需重新登录。
 
 ### US-04 管理员重置他人密码
 - 作为持有 user:reset-password 的管理员，我要把遗忘密码的账号重置为可用状态。
 - Given 目标为普通用户且操作人已绑定 TOTP；When 提交重置（携动态码）；Then 后端生成强随机密码并在本次响应中明文返回一次，目标用户全部会话吊销，下次登录 mustChangePwd=true。
 - Given 目标为超管（id=1）且操作人非本人；When 提交；Then 拒绝（超管保护）。
 - Given 操作人未绑定 TOTP；When 提交（stepup-required=true 且未绑定放行并告警）；Then 放行，但告警通道记录该缺口。
 
 ### US-05 Excel 批量导入用户
 - 作为系统管理员，我要按模板批量导入用户。
 - Given 模板中密码列留空；When 导入；Then 用户以系统默认密码落库（BCrypt），下次登录须改密。
 - Given 批内存在重复用户名或必填缺失；When 导入；Then 校验失败并返回明确错误，不产生半成品数据。
 - Given 操作人无 user:add；When 调导入端点；Then 网关 api_path 授权或按钮码校验拒绝。
 
 ### US-06 按钮级授权
 - 作为系统管理员，我要把「用户导出」按钮权限授给指定角色。
 - Given 角色未勾选 user:export；When 该角色用户访问用户列表页；Then 页面正常加载（page 端点仅网关授权），但导出按钮不显示、直调 export 端点被 ButtonPermissionChecker 403。
 - When 为角色全量勾选含 user:export 的权限集并提交；Then sys_role_permission 全量覆盖，相关用户权限快照刷新，导出按钮可见且可用。
 
 ### US-07 角色互斥校验
 - 作为安全审计岗，我要保证同一账号不能同时持有 SYS_ADMIN 与 DATA_AUDITOR。
 - Given 用户当前持有 SYS_ADMIN；When 更新用户绑定 DATA_AUDITOR（保留 SYS_ADMIN）；Then 互斥校验失败，改绑被拒绝。
 - Given 角色组授予的角色集合含互斥角色；When 通过组绑定间接引入；Then 校验同样失败（对目标角色全量集合校验）。
 - Given 目标组授予含超管角色；When 非超管本人操作；Then 拒绝。
 
 ### US-08 角色改码保护
 - 作为系统管理员，我要修改非内置角色的 roleCode 且系统对高危动作二次确认。
 - Given 非内置角色；When 更新 roleCode（未携 step-up 动态码）；Then 拒绝。
 - When 携动态码提交；Then 改码成功（roleCode 是互斥矩阵与网关授权关联键，操作入审计链）。
 - Given 内置角色；When 尝试改码；Then 一律拒绝。
 
 ### US-09 菜单授权与快照生效
 - 作为系统管理员，我要为新角色配置菜单树与按钮权限并验证生效。
 - Given 新角色已建；When 提交菜单授权（全量覆盖）与权限点授权；Then sys_role_menu/sys_role_permission 更新，相关用户权限快照刷新（重建而非删除，避免误伤会话）。
 - When 该角色用户刷新页面；Then /menu/current 返回新菜单树驱动前端路由。
 - When 菜单树缓存；Then 写操作后 @CacheEvict 全清，5 分钟 TTL 内无脏读。
 
 ### US-10 删除用户
 - 作为系统管理员，我要离职账号删除并立即失效其会话。
 - Given 目标为普通用户且操作人已过 step-up；When 逻辑删；Then 用户标记删除、级联清角色/角色组关联、权限快照清除、Refresh Token 吊销。
 - Given 目标为超管；When 提交删除；Then 拒绝。
 
 ### US-11 审计员导出操作日志
 - 作为数据审计员，我要按条件导出操作日志留档。
 - Given 筛选时间范围命中 8000 条；When 发起导出；Then 返回 xlsx（列=模块/操作/描述/请求方法/URI/操作人/耗时/状态/IP/时间），不含 TEXT 大字段，公式注入已中和。
 - Given 命中 12000 条；When 发起导出；Then 被单次 10000 条上限拒绝或截断（按实际实现），审计注解记录本次导出操作。
 - Given 无 log 域 api_path 授权；When 直调导出；Then 网关 403 并入访问审计。
 
 ### US-12 审计链完整性校验
 - 作为安全审计员，我要定期校验审计日志未被篡改。
 - Given admin_audit_log 链完整；When 手工触发 /audit-logs/verify 或等待每日 03:10 巡检；Then 校验通过。
 - Given 存量 v1 行与 v2 长度前缀行并存；When 校验；Then 双格式兼容复核通过。
 - Given 链中任一行被篡改；When 校验；Then 返回断链定位（failedAt），ERROR 日志供告警采集。
 
 ### US-13 死信重放补录
 - 作为运维/审计岗，我要在 MQ 故障后补录丢失日志。
 - Given log_dead_letter 存在 replay_time 为空且非 poison 的记录；When 以权限编码 log:deadletter:replay 或 admin 白名单身份触发重放；Then 按消费组→原主题映射重投（默认 500 条，上限 1000），成功回填 replay_time/replay_result。
 - Given 无权限且不在白名单；When 触发；Then fail-closed 403。
 - Given 重放部分失败；When 查看 result.failed；Then 失败条数记录在案，可再次重放。
 
 ## 5. 页面-接口对应
 
 管理端主要页面与后端端点组映射（端点组以盘点 Controller 划分；「permit」指 auth.permit-paths 放行清单覆盖）：
 
 | 管理端页面 | 主要端点组 | 关键端点示例 | 备注 |
 | --- | --- | --- | --- |
 | 登录页 | 认证（白名单） | /user/login、/user/login/totp、/user/captcha、/auth/refresh | SM4 上行加密不豁免 |
 | 首页/引导 | 用户自助 | /user/guide/status、/user/guide/complete、/menu/current（permit） | 引导完成前首页自动弹出 |
 | 个人信息页 | 用户自助 | /user/profile/current、/user/profile/verify-password、/user/profile、/user/password | 改资料先验密码 |
 | 安全中心（TOTP） | TOTP | /user/totp/status、/user/totp/bind、/user/totp/enable、/user/totp/disable | 停用需当前动态码 |
 | 外观设置 | 皮肤 | /user/skin（GET/POST） | self-scoped |
 | 用户管理列表 | SysUserController | /user/page、/user/detail、/user（增）、/user/update、/user/delete、/user/batch-delete、/user/status、/user/reset-password | 按钮 user:view/add/edit/delete/status/reset-password |
 | 用户导入导出 | SysUserImportController + export | /user/import/template、/user/import、/user/export | user:add / user:export |
 | 角色管理 | SysRoleController | /role/page、/role/detail、/role/list、/role/baseDetail、/role（增）、/role/update、/role/delete、/role/menus(/query)、/role/permissions(/query)、/role/users(/query) | assign 三码 + step-up |
 | 角色组管理 | SysRoleGroupController | /role-group/page、/role-group/list、/role-group/detail、/role-group（增）、/role-group/update、/role-group/delete、/role-group/batch-delete | role-group:add/edit/delete |
 | 菜单管理 | SysMenuController | /menu/tree、/menu/current（permit）、/menu/list、/menu/detail、/menu（增）、/menu/update、/menu/delete | 删除需 step-up |
 | 权限点管理 | SysPermissionController | /permission/page、/permission/list、/permission/menu、/permission/detail、/permission（增）、/permission/update、/permission/delete | — |
 | 部门管理 | SysDepartmentController + Import | /dept/tree、/dept/list（permit）、/dept/detail、/dept（增）、/dept/update、/dept/delete、/dept/import(/template) | dept:add/edit/delete |
 | 系统配置 | SysConfigController | /config/public（白名单）、/config（GET/POST） | sys-config:edit |
 | 消息中心 | SysMessageController | /message/page、/message/unread-count、/message/read、/message/read-all、/message/delete、/message/clear | delete/clear 需按钮码 |
 | 操作/异常/访问日志查询 | LogController | /log/operation/page、/log/operation/detail、/log/operation/export、/log/exception/(page,detail)、/log/access/(page,detail) | 导出≤10000 条 |
 | 审计链查询与校验 | AuditLogController | /log/audit-logs、/log/audit-logs/verify | pageSize 1–200 |
 | 死信管理 | DeadLetterController | /log/dead-letter/replay | log:deadletter:replay 或白名单 |
 | 网关全局 | admin-gateway 过滤器 | （无 REST 端点） | 全部响应经此：SM4、身份头、访问审计、方法白名单 |
 
 ## 6. 非功能需求（从代码观察）
 
 ### 6.1 安全
 
 | 项 | 现状 |
 | --- | --- |
 | 传输加密 | 网关 SM4 上行强制（POST/PUT 等）、下行开关默认关；SM4/CBC+随机 IV，可选 HMAC-SM3 ETM |
 | 防爆破 | 账号 5 次/30 分钟 + IP 20 次/15 分钟 + 图形验证码 + 401 审计限速（ip+path 每分钟 1 条） |
 | 默认拒绝 | 路径授权默认拒绝 + 菜单兜底默认关闭；/check 响应契约 fail-closed；内部鉴权未配令牌全拒；X-Real-IP 仅可信代理采信 |
 | fail-open 例外 | Token 黑名单校验遇 Redis 故障放行（已注销 Token 存活至自然过期，ERROR 告警）；401 审计限流失败放行（保审计不丢）；TrustedClientIpResolver 默认含 RFC1918（生产需收敛，启动 WARN） |
 | 身份防伪造 | 网关剥离+回写 6 身份头并 HMAC 签名；下游校验签名+时间窗；内网直连伪造不生效 |
 | 审计 | 操作日志（MQ 异步）+ 访问审计（含 401/403）+ 等保哈希链（安全模块写操作）+ 死信表兜底；参数递归脱敏 + SQL 日志脱敏 |
 | XSS/CSRF | 网关 XSS 扫描（64KB/10MB 上限）+ 写方法同源校验（Origin: null 默认拒绝） |
 | 下载防护 | nosniff + attachment + CSP sandbox |
 | 会话安全 | Refresh 单次轮换、登出全吊销、空闲超时 30 分钟、并发会话上限（可配）、禁用/删除/改密即吊销 |
 
 ### 6.2 性能
 
 | 项 | 现状 |
 | --- | --- |
 | 分页钳制 | DTO 层 pageSize≤200、pageNum≥1；SQL 层 PageBounds ≤500、pageNum≤100000，防全表拉取 |
 | 导出上限 | 操作日志单次 ≤10000 条，keyset 分批 500，流式写响应 |
 | 缓存 | menuTree RedisCache TTL 5 分钟（写清）；权限快照 7 天滑动；验证码 120s |
 | MQ 消费 | 三主消费者批拉取 50、重试 3 次；站内信 20ms/64 条微批；死信落库 Redis SETNX 去重（7 天） |
 | 大字段隔离 | 日志列表不含 TEXT/LONGTEXT 大字段（deferred join），详情按 id 取全列；keyword 不进大字段列 |
 | 网关超时 | admin-auth 调用连接 3s/响应 5s，超时 503 不兜底重试 |
 | COUNT | 日志分页准确 COUNT（未封顶；注释提及上限但实现未封顶） |
 
 ### 6.3 可观测
 
 | 项 | 现状 |
 | --- | --- |
 | 链路追踪 | 全服务 Zipkin/Brave；Result.traceId 优先 MDC traceId，回退 X-Request-Id（截 64 字符） |
 | 指标 | 各服务 Actuator + Micrometer Prometheus（/actuator/prometheus）；health show-details=never |
 | 审计 MQ | user-operation-log / operation-exception-log / access-audit-log 三主题异步投递，messageId 幂等；网关发送失败有界队列重试（10000 条/5s/单条 ≤5 次） |
 | 死信告警 | DLQ 消费者落库 + monitor-alert-event 生成站内 HIGH 告警 |
 | 日志 | logback 双通道（普通可丢 neverBlock=true；ERROR 同步 8192 队列不丢，审计证据）；全量滚动 190 天/10GB |
 
 ### 6.4 数据保留
 
 | 数据 | 策略 |
 | --- | --- |
 | 三张日志流水表 | 默认 200 天（等保 >6 个月），每日 03:30 分批清理（2000/批、单表单次 50 万），ClusterJobLock 集群互斥 |
 | admin_audit_log | 不清理（等保哈希链，长期留存） |
 | log_dead_letter | 不清理（待重放凭证） |
 | 应用日志 | 按天+100MB 滚动，保留 190 天，总量 10GB |
 | Redis 会话类 | 快照/Refresh 7d（滑动）、黑名单=剩余 TTL、验证码 120s、401 审计限速 1min |
 | 密码历史 | sys_user_password_history 持久留存（防撞最近 5 条） |
 | 冷归档 | 无（归档仅依赖保留期删除） |
 
 ## 7. 范围外与已知缺口
 
 以下为盘点明确标注的缺口或范围外项，列为产品/验收已知事项，不代表本批需求承诺修复：
 
 | 类别 | 项 | 盘点出处 |
 | --- | --- | --- |
 | 范围外 | monitor / BI / data-warehouse / terminal-monitoring 路由的网关后端能力（仅登记 7 条路由与 permit 放行） | admin-gateway §2 |
 | 范围外 | 站内消息的发送侧（monitor-service 生产 sys-message-event）与终端告警上游链路 | admin-api §4 |
 | 缺口 | 网关限流未生效：RateLimiterConfig 的 Redis 令牌桶 KeyResolver 已就绪但路由未挂载 RequestRateLimiter，当前限流仅登录侧防爆破与 401 审计限速 | admin-gateway §3 |
 | 缺口 | 日志库 sys_user_log 6 表未登入数据字典（字典标注「待接入后补登」），字段级登记/数据分级/孤儿校验未覆盖 | admin-log §5 |
 | 缺口 | 站内消息消费依赖 RocketMQ 可用性；消费者位于 admin-api，发送侧/上游告警链路在本批范围外，端到端告警时效未验证 | admin-api §4 |
 | 缺口 | CORS 兜底仅本机 3000 端口，生产域名需 Nacos 覆盖（本地兜底值不适配生产） | admin-gateway §3 |
 | 缺口 | 角色组（sys_user_role_group）字典标注「当前未启用」（0 行）；功能代码完整，启用与否待产品决策 | DICTIONARY 表清单 |
 | 缺口 | 遗留端点 POST /api/admin/user/vo（未脱敏详情）全仓无调用方，属攻击面冗余，建议后续下线——已下线（2026-11-22，ADV-117） | admin-api §2 |
 | 缺口 | TrustedClientIpResolver 默认可信代理含全部 RFC1918（fail-open），生产需 Nacos 显式收敛；网关 ClientIpUtil 默认空列表口径不同，两处配置需统一评审 | admin-auth §6 / admin-gateway §3 |
 | 缺口 | 日志 COUNT 无封顶（注释提及上限但实现未封顶），超大数据量分页 COUNT 存在性能风险 | admin-log §4 |
 | 缺口 | start-gateway.bat 硬编码 v1 路径与 jar 名（迁移遗留，不影响源码运行） | admin-gateway §6 |
 | 缺口 | Nacos 运行时配置（端口/中间件地址/retention/verify 参数生效值）、部署环境变量（MYSQL_LOG_USER 等）代码层无法确认，需运行时核实 | admin-log §6 |
 | 缺口 | 死信重放权限依赖权限种子 SQL（mysql/migration/20261115-admin-log-dlq-perm.sql），种子未导入时仅 admin 白名单可用 | admin-log §2.2 |
 
 ## 8. 事实源
 
 本文全部行为与参数均以下列代码盘点为事实基础（2026-11-21 完成，逐文件核读）：
 
 | 文件 | 内容 |
 | --- | --- |
 | docs/agents/v1-admin-docs/inventory/admin-api.md | admin-api 79 端点、业务流程、数据表、v1 差异 |
 | docs/agents/v1-admin-docs/inventory/admin-auth.md | admin-auth 鉴权机制、Token 体系、Redis key、审计 |
 | docs/agents/v1-admin-docs/inventory/admin-log.md | admin-log 端点、日志写入链路、哈希链、保留策略 |
 | docs/agents/v1-admin-docs/inventory/admin-gateway.md | admin-gateway 路由、过滤器链、SM4、身份头签名 |
 | docs/agents/v1-admin-docs/inventory/common.md | common 公共件（Result/分页/安全工具/AOP 审计） |
 
 数据表口径另参考：docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121，admin 平台库 17 张 sys_* 表）。
 
