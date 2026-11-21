# admin-api 模块代码盘点（v2 现状 · 2026-11-21）

> 盘点对象（事实源）：仓库 api/admin-api · v1 只读对照：C:\Users\Administrator\IdeaProjects4\ai-demo\api\admin-api。
> 口径：13 个 Controller、79 个端点逐一核读；实体/Mapper 表名以 resources/mapper XML 实际 SQL 为准；数据表说明对照 docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121）。

## 1. 模块职责概述

admin-api（启动类 UserApiApplication，spring.application.name=admin-api）是后台账号管理服务：提供用户 / 角色 / 角色组 / 菜单 / 权限点 / 部门 / 系统配置 / 站内消息的完整 RBAC 管理端 API，外加图形验证码、TOTP 双因素、皮肤偏好、用户与部门 Excel 导入导出、休眠账号定时禁用、站内信 MQ 消费等能力。

| 项 | 值 | 证据 |
| --- | --- | --- |
| 服务端口 | 8082 | application.yaml server.port |
| 上下文路径 | 无 server.servlet.context-path；经网关 /api/admin/** → lb://admin-api | gateway/admin-gateway application.yaml |
| 注册/配置中心 | Nacos（discovery + config，导入 admin-api.yaml / nacos-common.yaml） | application.yaml |
| 数据库 | MySQL（mybatis-spring-boot-starter；连接串库名 sys_user，XML 手写 SQL，下划线转驼峰） | application.yaml、resources/mapper/*.xml |
| 缓存 | Redis：spring.cache RedisCache（TTL 5m，menuTree 用）+ StringRedisTemplate（权限快照 / Refresh Token / 登录限速） | application.yaml、TokenService |
| 消息 | RocketMQ：审计 Producer 独立实例 admin-api-audit-producer；消费 topic sys-message-event | application.yaml、SysMessageEventConsumer |
| 可观测 | Actuator（health/info/metrics/prometheus，show-details=never）+ Zipkin 全采样 | application.yaml |
| 密码学 | BCrypt strength=10（SecurityBeanConfig）；TOTP 密钥 SM4 加密落库（SM4_KEY 环境变量）；JWT_SECRET/SM4_KEY 必须环境注入 | SecurityBeanConfig、TotpService、pom.xml |
| 其他依赖 | EasyExcel（导入导出）、spring-security-crypto、swagger-annotations-jakarta（springdoc 关闭）、ArchUnit（架构红线测试） | pom.xml |

包结构：controller / service(+impl) / mapper(+XML) / entity / vo / config / support（ButtonPermissionChecker、RoleMutexPolicy、StepUpTotpGuard）/ consumer / task / util。common 模块提供 Result/PageResult、@OperationLog 切面、JwtService、雪花 ID、ClusterJobLock、ServletRequestUtil 等公共件。

## 2. Controller 与端点清单

鉴权总口径：登录类路径（login、captcha、config/public）在网关白名单免登录；其余请求经 admin-gateway 按 JWT 鉴权并注入 X-User-Id / X-Username 身份头（网关签名校验口径，内网直连伪造不生效）。表中「需登录」= 网关 JWT；「按钮码」= 服务内 ButtonPermissionChecker 二次校验（权限快照存 Redis auth:permissions:*，与网关 /check 同源）；「step-up」= 已绑定 TOTP 的操作人必须携带动态码（StepUpTotpGuard）。

### SysUserController（/api/admin/user，用户管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| POST | /api/admin/user/login | 用户登录：验证码校验、BCrypt 验密、账号锁定+IP 限速；TOTP 启用时返回 preAuthToken 而非正式 Token | 免登录（白名单） |
| POST | /api/admin/user/login/totp | 双因素第二步：preAuthToken + 动态码 → 正式签发双 Token | 免登录（前缀白名单） |
| POST | /api/admin/user/logout | Token 加黑名单并注销 Refresh Token（body 可选 refreshToken） | 需登录 |
| POST | /api/admin/user/page | 分页查询用户（用户名/状态/部门筛选），列表脱敏手机号/邮箱，回填 roleIds/groupIds | 需登录（网关 api_path 前缀授权） |
| POST | /api/admin/user/detail | 用户详情（POST body IdSo）；非本人且非超管强制脱敏联系方式 | 需登录 + 按钮码 user:view |
| POST | /api/admin/user | 新增用户；密码复杂度校验；绑定角色/角色组时另需 step-up；BCrypt 加密落库 | 需登录 + user:add |
| POST | /api/admin/user/vo | 未脱敏详情（遗留端点，全仓无调用方） | 需登录 + user:edit |
| POST | /api/admin/user/update | 更新用户；超管保护；改 status 叠加 user:status；角色/角色组改绑需 role:assign-user + 互斥矩阵 + step-up；变更后失效权限快照 | 需登录 + user:edit（按变更叠加） |
| POST | /api/admin/user/delete | 逻辑删用户（级联清理角色/角色组关联），吊销会话；拒绝操作超管 | 需登录 + user:delete + step-up |
| POST | /api/admin/user/batch-delete | 批量逻辑删用户，逐个吊销会话 | 需登录 + user:delete + step-up |
| POST | /api/admin/user/export | 导出用户 xlsx（勾选或按筛选全量，EasyExcel） | 需登录 + user:export |
| GET | /api/admin/user/guide/status | 新人引导状态查询 | 需登录（X-User-Id 自助） |
| POST | /api/admin/user/guide/complete | 标记新人引导完成 | 需登录 |
| POST | /api/admin/user/profile/current | 查询本人资料 | 需登录（自助） |
| POST | /api/admin/user/profile/verify-password | 修改资料前校验登录密码（BCrypt），成功写短时编辑凭据（Redis） | 需登录（自助） |
| POST | /api/admin/user/profile | 修改本人资料（姓名/性别/手机号/邮箱） | 需登录（自助） |
| POST | /api/admin/user/password | 修改本人密码：旧密码校验、复杂度校验、防撞最近 N 条历史；成功后吊销全部会话 | 需登录（仅本人） |
| POST | /api/admin/user/reset-password | 管理员重置密码：后端生成强随机密码，明文仅本次响应返回一次；超管保护 + step-up；成功吊销目标会话 | 需登录 + user:reset-password + step-up |
| POST | /api/admin/user/status | 启用/禁用用户；禁用即清权限快照+吊销 Refresh Token | 需登录 + user:status |

### CaptchaController（/api/admin/user，登录验证码）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/user/captcha | 生成图形验证码（key+image，一次性销毁） | 免登录（白名单） |

### TotpController（/api/admin/user/totp，双因素）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/user/totp/status | 查询本人 TOTP 启用状态 | 需登录（X-User-Id 自助） |
| POST | /api/admin/user/totp/bind | 生成密钥与 otpauth 二维码 URI（已启用者禁止重绑） | 需登录 |
| POST | /api/admin/user/totp/enable | 校验动态码后启用 TOTP | 需登录 |
| POST | /api/admin/user/totp/disable | 校验当前动态码后停用 TOTP | 需登录 |

### SysUserSkinPreferenceController（/api/admin/user/skin，外观偏好）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/user/skin | 读取本人皮肤偏好（无记录回落 national-green） | 需登录（self-scoped，无 IDOR 面） |
| POST | /api/admin/user/skin | upsert 本人皮肤偏好（skinId 正则白名单） | 需登录 |

### SysUserImportController（/api/admin/user/import，用户批量导入）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/user/import/template | 下载用户导入 xlsx 模板（密码列留空=系统统一默认密码） | 需登录（网关前缀授权） |
| POST | /api/admin/user/import | Excel 批量导入用户（必填/批内唯一/格式校验 + 默认密码 + register BCrypt 落库） | 需登录 + user:add |

### SysRoleController（/api/admin/role，角色管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| POST | /api/admin/role/page | 分页查询角色（角色名/单位筛选） | 需登录（前缀授权） |
| POST | /api/admin/role/detail | 角色详情（含单位与关联数量统计） | 需登录 |
| GET | /api/admin/role/list | 全部角色列表（下拉用） | 需登录 |
| POST | /api/admin/role/baseDetail | 按 ID 查角色基础信息 | 需登录 |
| POST | /api/admin/role | 新增角色（roleCode 查重 + 唯一索引兜底） | 需登录 + role:add |
| POST | /api/admin/role/update | 更新角色；内置角色禁改 roleCode，非内置改码需 step-up（roleCode 是互斥矩阵/网关授权关联键） | 需登录 + role:edit（改码另需 step-up） |
| POST | /api/admin/role/delete | 逻辑删角色 | 需登录 + role:delete + step-up |
| POST | /api/admin/role/menus/query | 查角色已配菜单 ID 列表 | 需登录 |
| POST | /api/admin/role/menus | 分配角色菜单（全量覆盖 sys_role_menu） | 需登录 + role:assign-menu |
| POST | /api/admin/role/permissions/query | 查角色权限点 ID 列表（字符串化防 JS 精度丢失） | 需登录 |
| POST | /api/admin/role/permissions | 分配角色权限（全量覆盖 sys_role_permission） | 需登录 + role:assign-permission |
| POST | /api/admin/role/users/query | 查角色已分配用户 ID 列表（读侧与写同码收紧） | 需登录 + role:assign-user |
| POST | /api/admin/role/users | 分配角色用户（全量覆盖 sys_user_role，越权检查见 Service） | 需登录 + role:assign-user |

### SysRoleGroupController（/api/admin/role-group，角色组管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| POST | /api/admin/role-group/page | 分页查询角色组（关键字+单位筛选） | 需登录（前缀授权） |
| GET | /api/admin/role-group/list | 全部角色组列表（下拉用） | 需登录 |
| POST | /api/admin/role-group/detail | 角色组详情（组内角色、单位、关联用户数） | 需登录 |
| POST | /api/admin/role-group | 新增角色组（SaveCheck 分组校验；写 sys_role_group_role） | 需登录 + role-group:add |
| POST | /api/admin/role-group/update | 更新角色组（全量覆盖组内角色） | 需登录 + role-group:edit |
| POST | /api/admin/role-group/delete | 逻辑删角色组 | 需登录 + role-group:delete |
| POST | /api/admin/role-group/batch-delete | 批量逻辑删角色组 | 需登录 + role-group:delete |

### SysMenuController（/api/admin/menu，菜单管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/menu/tree | 全量菜单树（RedisCache menuTree，写操作全清） | 需登录 |
| GET | /api/admin/menu/current | 当前用户菜单树（按用户角色过滤，驱动前端路由） | 需登录 |
| GET | /api/admin/menu/list | 全部菜单平铺列表 | 需登录 |
| POST | /api/admin/menu/detail | 按 ID 查菜单（POST body IdSo） | 需登录 |
| POST | /api/admin/menu | 新增菜单 | 需登录 + menu:add |
| POST | /api/admin/menu/update | 更新菜单 | 需登录 + menu:edit |
| POST | /api/admin/menu/delete | 删菜单（存在子菜单先拒） | 需登录 + menu:delete + step-up |

### SysPermissionController（/api/admin/permission，权限点管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| POST | /api/admin/permission/page | 分页查询权限点（类型/菜单筛选） | 需登录（前缀授权） |
| GET | /api/admin/permission/list | 全部权限列表（可按 permType 过滤） | 需登录 |
| POST | /api/admin/permission/menu | 按菜单查权限点列表 | 需登录 |
| POST | /api/admin/permission/detail | 按 ID 查权限点 | 需登录 |
| POST | /api/admin/permission | 新增权限点 | 需登录 + permission:add |
| POST | /api/admin/permission/update | 更新权限点 | 需登录 + permission:edit |
| POST | /api/admin/permission/delete | 删除权限点 | 需登录 + permission:delete |

### SysDepartmentController（/api/admin/dept，部门管理）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/dept/tree | 部门树（Map 结构 VO） | 需登录 |
| GET | /api/admin/dept/list | 部门列表（名称/状态筛选） | 需登录 |
| POST | /api/admin/dept/detail | 按 ID 查部门详情 | 需登录 |
| POST | /api/admin/dept | 新增部门（VO → Service 拷贝，杜绝 deleted 字段注入） | 需登录 + dept:add |
| POST | /api/admin/dept/update | 更新部门 | 需登录 + dept:edit |
| POST | /api/admin/dept/delete | 逻辑删部门 | 需登录 + dept:delete |

### SysDepartmentImportController（/api/admin/dept/import，部门批量导入）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/dept/import/template | 下载部门导入 xlsx 模板 | 需登录（网关前缀授权） |
| POST | /api/admin/dept/import | Excel 批量导入部门 | 需登录 + dept:add |

### SysConfigController（/api/admin/config，系统配置）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/config/public | 公开配置 + 后端构建信息（登录页/关于弹窗） | 免登录（白名单） |
| GET | /api/admin/config | 管理端全量配置（含非公开键） | 需登录 |
| POST | /api/admin/config | 批量保存配置（键白名单 system.name/version/copyright/logo；Logo 限图片 data URI/URL，文本 ≤500 字） | 需登录 + sys-config:edit |

### SysMessageController（/api/admin/message，站内消息）

| 方法 | 路径 | 功能 | 权限 |
| --- | --- | --- | --- |
| GET | /api/admin/message/page | 分页查询我的消息（readFlag/msgType/refType/排除重启/未过期过滤） | 需登录（X-User-Id 自助，无主查询拒绝） |
| GET | /api/admin/message/unread-count | 我的未读数 | 需登录 |
| POST | /api/admin/message/read | 标记单条已读（仅本人消息） | 需登录 |
| POST | /api/admin/message/read-all | 全部标记已读 | 需登录 |
| POST | /api/admin/message/delete | 勾选/单条删除我的消息 | 需登录 + sys-message:delete |
| POST | /api/admin/message/clear | 清空我的全部消息 | 需登录 + sys-message:clear |

端点合计：79（用户 19 + 验证码 1 + TOTP 4 + 皮肤 2 + 用户导入 2 + 角色 13 + 角色组 7 + 菜单 7 + 权限点 7 + 部门 6 + 部门导入 2 + 配置 3 + 消息 6）。

## 3. 领域实体与数据表

实体在 com.aidemo.api.admin.entity（POJO，无 @TableName；表映射由 XML SQL 承载）。Mapper XML 实际触达 15 张表，其中 14 张有实体与对应 Mapper；sys_scheduler_job_slot 经 common 的 ClusterJobLock 写入，无实体。

| 实体类 | Mapper（接口 + XML） | 主要表 | 字典说明 |
| --- | --- | --- | --- |
| SysUser | SysUserMapper | sys_user | 用户（BCrypt password、SM4 totp_secret、guide_completed_time、逻辑删） |
| SysUserRole | SysUserRoleMapper | sys_user_role（联查 sys_user） | 用户-角色关联 |
| SysUserRoleGroup | SysUserRoleGroupMapper | sys_user_role_group | 用户-角色组关联（字典标注当前未启用） |
| SysUserPasswordHistory | SysUserPasswordHistoryMapper | sys_user_password_history | 密码历史（防重复密码） |
| SysUserSkinPreference | SysUserSkinPreferenceMapper | sys_user_skin_preference | 用户皮肤偏好（user_id 主键，一人一条） |
| SysRole | SysRoleMapper | sys_role | 角色（role_code 唯一、dept_id 归属单位） |
| SysRoleGroup | SysRoleGroupMapper | sys_role_group | 角色组（部门维度角色集合） |
| —（无独立实体，XML 直操作） | SysRoleGroupRoleMapper | sys_role_group_role | 角色组-角色关联 |
| SysRoleMenu | SysRoleMenuMapper | sys_role_menu（联查 sys_role） | 角色-菜单授权 |
| SysRolePermission | SysRolePermissionMapper | sys_role_permission（联查 sys_permission） | 角色-权限授权 |
| SysPermission | SysPermissionMapper | sys_permission（联查 sys_role 等） | 权限点（perm_code 如 user:add，api_path 网关授权） |
| SysMenu | SysMenuMapper | sys_menu（联查 sys_role_menu / sys_user_role 等） | 菜单树（目录/菜单两级） |
| SysDepartment | SysDepartmentMapper | sys_dept | 部门树（自关联 parent_id=0 顶级） |
| SysConfig | SysConfigMapper | sys_config | 系统配置 KV（is_public 公开键） |
| SysMessage | SysMessageMapper | sys_message | 站内消息（dedup_key 幂等） |
| —（无实体） | common ClusterJobLock / SchedulerSlotStore | sys_scheduler_job_slot | 调度占位槽（休眠任务互斥） |

未覆盖：monitor_rule（监控域遗留）与日志库 sys_user_log 不在本模块。

## 4. 关键业务流程

| 流程 | 链路与关键逻辑 |
| --- | --- |
| 登录 | Controller（验证码 → clientIp → service.login）→ BCrypt 验密 → 账号锁定（连续失败 5 次锁 30 分钟，INCR+TTL Lua 原子）+ IP 限速（15 分钟 20 次，用户不存在也计数，防键空间 DoS）→ TOTP 启用则发一次性 preAuthToken → completeLogin：更新登录时间/IP → TokenService.createTokenWithPermissions（JWT 双 Token：Access + Refresh UUID 7 天）→ 权限快照（menuPaths/permCodes/apiPaths/mustChangePwd）写 Redis auth:permissions:* → 组装 LoginVO（roleIds 从 sys_user_role 组装、deptName 回填、mustChangePwd 按 pwdResetTime/90 天策略） |
| Token/权限快照 | TokenService：auth:refresh:*（本体）+ auth:refresh-ids:{userId}（用户索引，支持整体吊销）+ session:reg:{userId} ZSet（SEC-014 并发会话上限，超限裁剪最旧）；权限快照 TTL 与 Refresh 对齐；禁用/删除/改密/重置密码统一清快照 + 吊销 Refresh Token |
| 按钮/接口授权 | 网关按 sys_permission.api_path 前缀放行 → 服务内 ButtonPermissionChecker.require(request, permCode) 以 X-User-Id 反查 Redis 权限快照二次校验（SEC-005），返回操作人 ID；高危操作再过 StepUpTotpGuard（stepup-required=true，未绑定放行并告警）与超管保护（id=1 仅超管本人可改） |
| 角色互斥 | RoleMutexPolicy（SEC-011）：默认 SYS_ADMIN↔DATA_AUDITOR 互斥组（aidemo.security.role-mutex-groups 可配，畸形配置 fail-fast）；改绑用户角色/角色组时对目标角色全量集合（含组授予角色）做互斥校验；组授予含超管角色（roleId=1）仅超管本人可授 |
| 用户增删改 | 新增/导入：PasswordValidator 复杂度校验 + BCrypt(10) 落库；update 角色改绑走越权+互斥+step-up；删除/批量删除为逻辑删 + 级联清 sys_user_role/sys_user_role_group + 会话吊销；修改密码比对 sys_user_password_history 最近 N 条防重复 |
| 菜单/权限 | SysMenuServiceImpl 全量取菜单内存组树；@Cacheable menuTree（spring.cache Redis，TTL 5m），增删改与角色菜单分配 @CacheEvict 全清；getCurrentUserMenuTree 按用户角色（直授 + 组授予）过滤；SysRoleServiceImpl 分配菜单/权限为关联表全量覆盖并清相关用户权限快照 |
| 部门/配置 | 部门树自关联 parent_id=0 递归构建；Excel 导入走 EasyExcel 模板 + 批量校验；SysConfigService 键白名单 upsert（system.name/version/copyright/logo），Logo 限图片格式，公开键经 is_public=1 免鉴权读取 |
| 站内信 | SysMessageEventConsumer 消费 RocketMQ topic sys-message-event（monitor/终端告警等）→ dedup_key 规则（ALARM:* / ALERT:* / RESTART:* / ALARM_BATCH:*）生成幂等键 → SysMessageBatchWriter 20ms/64 条微批 INSERT IGNORE 落 sys_message；用户侧仅读写本人消息 |
| 定时任务 | DormantAccountTask（SEC-015，每日 03:40，开关默认关）：扫 last_login_time 超 dormant-days（默认 90 天）启用账号 → 批量禁用 + 吊销会话；多实例互斥走 ClusterJobLock.runOnce（sys_scheduler_job_slot 按日槽位，MySQL 唯一索引裁决） |

## 5. 与 v1 的差异线索

| 维度 | v2 现状 | v1 对照 | 结论 |
| --- | --- | --- | --- |
| 包名 | com.aidemo.api.admin | com.aidemo.api.admin | 无 ai.demo.v2 系包名；仅 Maven groupId 为 ai.demo，类名/包名与 v1 同构 |
| Controller 集合 | 13 个 Controller / 79 端点 | 同样 13 个 Controller 文件 | v2 是 v1 的延续迁移，未见结构性删减；差异主要体现在安全整改注记（SEC/COD 系列）与 URL去ID 改造 |
| URL 风格 | 含 ID 类参数的 GET 翻转为 POST body（IdSo）；page/detail/menus/query 等为 POST | 改造痕迹以 //@AI-GEN:2026-11-11 注记为准 | 「URL去ID」是近期改造（api_path 裸路径前缀匹配、零种子改动） |
| application.yaml | 与 v1 逐行一致（端口/中间件/actuator/zipkin 同口径） | C:\Users\Administrator\IdeaProjects4\ai-demo\api\admin-api\src\main\resources\application.yaml | 配置层无 v2 特有差异，运行时以 Nacos 远端配置为准 |

注：仅做「差异线索」级对照，未逐文件 diff（v1 只读，v2 未做包重构）。

## 6. 产品视角备注（对应管理端功能页面）

| 接口域 | 推断的管理端页面 |
| --- | --- |
| /user 登录/验证码/TOTP/引导/皮肤/profile | 登录页（验证码+双因素+强制改密）、新人引导、用户菜单「外观」、个人信息页 |
| /user page/detail/新增/导入导出/状态/重置密码 | 系统管理-用户管理列表页（查询/新增/编辑/启停/删除/批量删/Excel 导入导出/重置密码弹窗） |
| /role 全套 | 系统管理-角色管理（列表、新增/编辑、菜单授权树、权限点勾选、成员分配） |
| /role-group 全套 | 系统管理-角色组管理（组列表、组内角色配置、组员维护） |
| /menu 全套 | 系统管理-菜单管理（菜单树维护、目录/菜单两级） |
| /permission 全套 | 系统管理-权限点管理（按钮级 perm_code + API 路径授权） |
| /dept 全套 | 组织管理-部门管理（部门树 + Excel 导入） |
| /config 全套 | 系统管理-系统配置（系统名称/版本/版权/Logo，登录页与「关于」弹窗消费 /config/public） |
| /message 全套 | 右上角消息中心/系统消息页（未读角标、告警弹窗，重启确认按钮依赖 expire_time/event_id） |
| 休眠任务/角色互斥/TOTP step-up | 非独立页面：分别服务账号安全策略、三权分立角色配置约束、管理员高危操作二次确认 |

权限编码种子侧印证页面粒度：user/role/role-group/menu/permission/dept/sys-config/sys-message 各域独立 add/edit/delete 码；role 另有 assign-menu/assign-permission/assign-user；user 另有 view/status/export/reset-password。
