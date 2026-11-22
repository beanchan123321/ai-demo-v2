# admin-api 技术开发文档

> 版本：v1.0 · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先；已通过独立验收（PASS WITH NOTES，2026-11-21）。
> 事实源：docs/agents/v1-admin-docs/inventory/admin-api.md（盘点 2026-11-21）+ 仓库代码抽查核对（启动类、pom、application.yaml、SecurityProperties）。数据表字段说明引用 docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121），本文不复制字段定义。

## 1. 模块概述

admin-api 是后台账号管理服务，提供用户 / 角色 / 角色组 / 菜单 / 权限点 / 部门 / 系统配置 / 站内消息的完整 RBAC 管理端 API，外加图形验证码、TOTP 双因素、皮肤偏好、用户与部门 Excel 导入导出、休眠账号定时禁用、站内信 MQ 消费等能力。服务经 admin-gateway 暴露：网关路由 /api/admin/** → lb://admin-api。

| 项 | 值 | 证据 |
| --- | --- | --- |
| 服务名 | spring.application.name=admin-api | application.yaml |
| 服务端口 | 8082 | application.yaml server.port |
| 上下文路径 | 未配置 server.servlet.context-path（经网关 /api/admin/** 转发） | application.yaml、gateway/admin-gateway application.yaml |
| 启动类 | com.aidemo.api.admin.UserApiApplication（@SpringBootApplication 扫描 com.aidemo.api.admin + com.aidemo.common；@EnableCaching、@EnableScheduling、@EnableDiscoveryClient、@MapperScan("com.aidemo.api.admin.mapper")） | UserApiApplication.java |
| 包名 | com.aidemo.api.admin（controller/service/mapper/entity/vo/config/support/consumer/task/util 子包）。注意：仅 Maven groupId 为 ai.demo，Java 包名不是 ai.demo.v2.*，与 v1 同构 | 目录树、pom.xml |

## 2. 架构与依赖

### 2.1 分层结构

请求链路：admin-gateway（JWT 鉴权 + 身份头注入）→ Controller（VO 校验、@OperationLog 审计）→ Service(+Impl)（业务逻辑、RBAC 校验）→ Mapper（XML 手写 SQL，下划线转驼峰）→ MySQL。支撑层：

| 层/包 | 职责 |
| --- | --- |
| controller | 13 个 Controller，VO 校验 + 服务调用，写操作挂 @OperationLog |
| service / service.impl | 业务实现：RBAC、密码策略、Token 签发、菜单树、幂等消费等 |
| mapper + resources/mapper/*.xml | MyBatis 接口 + XML SQL（表映射由 XML 承载，实体无 @TableName） |
| entity / vo | 数据库 POJO 与请求/响应 VO |
| config | SecurityBeanConfig（BCrypt strength=10）、缓存、MQ 等装配 |
| support | ButtonPermissionChecker（按钮级二次校验）、RoleMutexPolicy（角色互斥）、StepUpTotpGuard（TOTP 二次确认） |
| consumer | SysMessageEventConsumer（RocketMQ 站内信消费） |
| task | DormantAccountTask（休眠账号禁用定时任务） |
| util | 模块内工具支撑 |

common 模块提供公共件：Result/PageResult、@OperationLog 切面、JwtService、雪花 ID（IdUtil）、ClusterJobLock、ServletRequestUtil 等。

### 2.2 依赖服务与中间件

| 中间件 | 用途 | 关键证据 |
| --- | --- | --- |
| MySQL（库名 sys_user） | 全部 RBAC 业务表读写；MyBatis XML 手写 SQL | application.yaml、resources/mapper/*.xml |
| Redis | ① spring.cache RedisCache（TTL 5m，menuTree 缓存）；② StringRedisTemplate 权限快照 auth:permissions:{userId}、Refresh Token（auth:refresh:*）、登录限速（验证码、失败锁定、IP 限速） | application.yaml、TokenService |
| RocketMQ | ① 审计 Producer（独立实例 admin-api-audit-producer，配合 common @OperationLog 切面投递操作日志）；② 消费 topic sys-message-event（站内信） | application.yaml、SysMessageEventConsumer |
| Nacos | 注册中心 + 配置中心（spring.config.import: admin-api.yaml + nacos-common.yaml，optional 导入，本地 application.yaml 兜底） | application.yaml |
| Zipkin/Actuator | 全采样链路追踪 + health/info/metrics/prometheus（show-details=never） | application.yaml |

### 2.3 关键依赖组件

| 组件 | 用途 |
| --- | --- |
| EasyExcel | 用户/部门 xlsx 导入导出 |
| spring-security-crypto | BCrypt(strength=10) 密码哈希 |
| springdoc（默认关闭） | swagger-annotations-jakarta 仅注解用；网关不保留 /v3/api-docs 路由 |
| ArchUnit | 架构红线测试 |

## 3. 接口清单（13 Controller / 79 端点）

鉴权总口径：

- 「免登录」= 网关白名单路径（login、captcha、config/public 等）；
- 「需登录」= admin-gateway JWT 鉴权，并注入 X-User-Id / X-Username 身份头（网关签名校验口径，内网直连伪造不生效）；
- 「按钮码」= 服务内 ButtonPermissionChecker 二次校验（权限快照存 Redis auth:permissions:*，与网关 /check 同源）；
- 「step-up」= 已绑定 TOTP 的操作人必须携带动态码（StepUpTotpGuard）。

### 3.1 SysUserController（/api/admin/user，用户管理，19 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/admin/user/login | 用户登录：验证码校验、BCrypt 验密、账号锁定 + IP 限速；TOTP 启用时返回 preAuthToken 而非正式 Token | 免登录（白名单） |
| POST | /api/admin/user/login/totp | 双因素第二步：preAuthToken + 动态码 → 正式签发双 Token | 免登录（前缀白名单） |
| POST | /api/admin/user/logout | Token 加黑名单并注销 Refresh Token（body 可选 refreshToken） | 需登录 |
| POST | /api/admin/user/page | 分页查询用户（用户名/状态/部门筛选），列表脱敏手机号/邮箱，回填 roleIds/groupIds | 需登录（网关 api_path 前缀授权） |
| POST | /api/admin/user/detail | 用户详情（POST body IdSo）；非本人且非超管强制脱敏联系方式 | 需登录 + 按钮码 user:view |
| POST | /api/admin/user | 新增用户；密码复杂度校验；绑定角色/角色组时另需 step-up；BCrypt 加密落库 | 需登录 + user:add |
| POST | /api/admin/user/vo | 未脱敏详情（遗留端点，全仓无调用方）——已下线（2026-11-22，ADV-117） | 需登录 + user:edit |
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
| POST | /api/admin/user/status | 启用/禁用用户；禁用即清权限快照 + 吊销 Refresh Token | 需登录 + user:status |

### 3.2 CaptchaController（/api/admin/user，登录验证码，1 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/user/captcha | 生成图形验证码（key+image，一次性销毁） | 免登录（白名单） |

### 3.3 TotpController（/api/admin/user/totp，双因素，4 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/user/totp/status | 查询本人 TOTP 启用状态 | 需登录（X-User-Id 自助） |
| POST | /api/admin/user/totp/bind | 生成密钥与 otpauth 二维码 URI（已启用者禁止重绑） | 需登录 |
| POST | /api/admin/user/totp/enable | 校验动态码后启用 TOTP | 需登录 |
| POST | /api/admin/user/totp/disable | 校验当前动态码后停用 TOTP | 需登录 |

### 3.4 SysUserSkinPreferenceController（/api/admin/user/skin，外观偏好，2 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/user/skin | 读取本人皮肤偏好（无记录回落 national-green） | 需登录（self-scoped，无 IDOR 面） |
| POST | /api/admin/user/skin | upsert 本人皮肤偏好（skinId 正则白名单） | 需登录 |

### 3.5 SysUserImportController（/api/admin/user/import，用户批量导入，2 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/user/import/template | 下载用户导入 xlsx 模板（密码列留空 = 系统统一默认密码） | 需登录（网关前缀授权） |
| POST | /api/admin/user/import | Excel 批量导入用户（必填/批内唯一/格式校验 + 默认密码 + BCrypt 落库） | 需登录 + user:add |

### 3.6 SysRoleController（/api/admin/role，角色管理，13 个）

| 方法 | 路径 | 功能 | 权限要求 |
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

### 3.7 SysRoleGroupController（/api/admin/role-group，角色组管理，7 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/admin/role-group/page | 分页查询角色组（关键字 + 单位筛选） | 需登录（前缀授权） |
| GET | /api/admin/role-group/list | 全部角色组列表（下拉用） | 需登录 |
| POST | /api/admin/role-group/detail | 角色组详情（组内角色、单位、关联用户数） | 需登录 |
| POST | /api/admin/role-group | 新增角色组（SaveCheck 分组校验；写 sys_role_group_role） | 需登录 + role-group:add |
| POST | /api/admin/role-group/update | 更新角色组（全量覆盖组内角色） | 需登录 + role-group:edit |
| POST | /api/admin/role-group/delete | 逻辑删角色组 | 需登录 + role-group:delete |
| POST | /api/admin/role-group/batch-delete | 批量逻辑删角色组 | 需登录 + role-group:delete |

### 3.8 SysMenuController（/api/admin/menu，菜单管理，7 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/menu/tree | 全量菜单树（RedisCache menuTree，写操作全清） | 需登录 |
| GET | /api/admin/menu/current | 当前用户菜单树（按用户角色过滤，驱动前端路由） | 需登录 |
| GET | /api/admin/menu/list | 全部菜单平铺列表 | 需登录 |
| POST | /api/admin/menu/detail | 按 ID 查菜单（POST body IdSo） | 需登录 |
| POST | /api/admin/menu | 新增菜单 | 需登录 + menu:add |
| POST | /api/admin/menu/update | 更新菜单 | 需登录 + menu:edit |
| POST | /api/admin/menu/delete | 删菜单（存在子菜单先拒） | 需登录 + menu:delete + step-up |

### 3.9 SysPermissionController（/api/admin/permission，权限点管理，7 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/admin/permission/page | 分页查询权限点（类型/菜单筛选） | 需登录（前缀授权） |
| GET | /api/admin/permission/list | 全部权限列表（可按 permType 过滤） | 需登录 |
| POST | /api/admin/permission/menu | 按菜单查权限点列表 | 需登录 |
| POST | /api/admin/permission/detail | 按 ID 查权限点 | 需登录 |
| POST | /api/admin/permission | 新增权限点 | 需登录 + permission:add |
| POST | /api/admin/permission/update | 更新权限点 | 需登录 + permission:edit |
| POST | /api/admin/permission/delete | 删除权限点 | 需登录 + permission:delete |

### 3.10 SysDepartmentController（/api/admin/dept，部门管理，6 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/dept/tree | 部门树（Map 结构 VO） | 需登录 |
| GET | /api/admin/dept/list | 部门列表（名称/状态筛选） | 需登录 |
| POST | /api/admin/dept/detail | 按 ID 查部门详情 | 需登录 |
| POST | /api/admin/dept | 新增部门（VO → Service 拷贝，杜绝 deleted 字段注入） | 需登录 + dept:add |
| POST | /api/admin/dept/update | 更新部门 | 需登录 + dept:edit |
| POST | /api/admin/dept/delete | 逻辑删部门 | 需登录 + dept:delete |

### 3.11 SysDepartmentImportController（/api/admin/dept/import，部门批量导入，2 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/dept/import/template | 下载部门导入 xlsx 模板 | 需登录（网关前缀授权） |
| POST | /api/admin/dept/import | Excel 批量导入部门 | 需登录 + dept:add |

### 3.12 SysConfigController（/api/admin/config，系统配置，3 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/config/public | 公开配置 + 后端构建信息（登录页/关于弹窗） | 免登录（白名单） |
| GET | /api/admin/config | 管理端全量配置（含非公开键） | 需登录 |
| POST | /api/admin/config | 批量保存配置（键白名单 system.name/version/copyright/logo；Logo 限图片 data URI/URL，文本 ≤500 字） | 需登录 + sys-config:edit |

### 3.13 SysMessageController（/api/admin/message，站内消息，6 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/admin/message/page | 分页查询我的消息（readFlag/msgType/refType/排除重启/未过期过滤） | 需登录（X-User-Id 自助，无主查询拒绝） |
| GET | /api/admin/message/unread-count | 我的未读数 | 需登录 |
| POST | /api/admin/message/read | 标记单条已读（仅本人消息） | 需登录 |
| POST | /api/admin/message/read-all | 全部标记已读 | 需登录 |
| POST | /api/admin/message/delete | 勾选/单条删除我的消息 | 需登录 + sys-message:delete |
| POST | /api/admin/message/clear | 清空我的全部消息 | 需登录 + sys-message:clear |

端点合计：79（用户 19 + 验证码 1 + TOTP 4 + 皮肤 2 + 用户导入 2 + 角色 13 + 角色组 7 + 菜单 7 + 权限点 7 + 部门 6 + 部门导入 2 + 配置 3 + 消息 6）。

## 4. 核心流程

| 流程 | 链路与关键逻辑 |
| --- | --- |
| 登录与双 Token 签发 | Controller（验证码 → clientIp → service.login）→ BCrypt 验密 → 账号锁定（连续失败 5 次锁 30 分钟，Redis INCR+TTL Lua 原子）+ IP 限速（15 分钟 20 次，用户不存在也计数，防键空间 DoS）→ TOTP 启用则发一次性 preAuthToken（第二步 /login/totp 换正式 Token）→ completeLogin：更新登录时间/IP → TokenService.createTokenWithPermissions（JWT 双 Token：Access + Refresh UUID，Refresh TTL 7 天）→ 权限快照（menuPaths/permCodes/apiPaths/mustChangePwd）写 Redis auth:permissions:{userId} → 组装 LoginVO（roleIds 从 sys_user_role 组装、deptName 回填、mustChangePwd 按 pwdResetTime/90 天策略） |
| Token 与权限快照治理 | TokenService 维护 auth:refresh:{uuid}（本体）+ auth:refresh-ids:{userId}（用户索引，支持整体吊销）+ session:reg:{userId} ZSet（SEC-014 并发会话上限，超限裁剪最旧）；权限快照 TTL 与 Refresh 对齐；禁用/删除/改密/重置密码统一清快照 + 吊销 Refresh Token；admin-auth /check 与 /refresh 读同一快照 |
| 密码策略 | 新增/导入/改密走 PasswordValidator 复杂度校验（等保三级，common 提供）；修改密码比对 sys_user_password_history 最近 N 条防重复；超 90 天未改密（pwdResetTime 判定）→ 权限快照 mustChangePwd=true，改密完成前 admin-auth 只放行 logout/menu/current/user/password |
| 防爆破锁定 | 账号维度：login:fail:{username} 连续失败 5 次锁 30 分钟（Lua 原子 INCR+TTL）；IP 维度：login:fail:ip:{sha256(ip)} 15 分钟 20 次，用户不存在类失败也计入，防键空间探测 |
| RBAC 缓存写入 | 登录成功后 TokenService 把角色聚合出的菜单路径/权限编码/API 路径写入 Redis auth:permissions:{userId}（JSON，TTL 7 天，活跃滑动续期）；网关 /check 与服务内 ButtonPermissionChecker 同源读取；菜单/权限/用户变更时按用户失效快照 |
| 菜单树构建 | SysMenuServiceImpl 全量取菜单内存组树；@Cacheable menuTree（spring.cache Redis，TTL 5m），增删改与角色菜单分配 @CacheEvict 全清；getCurrentUserMenuTree 按用户角色（直授 sys_user_role + 组授予 sys_role_group_role）过滤 |
| 按钮级权限二次校验 | 网关按 sys_permission.api_path 前缀放行后，服务内 ButtonPermissionChecker.require(request, permCode) 以 X-User-Id 反查 Redis 权限快照二次校验（SEC-005），返回操作人 ID；高危操作再过 StepUpTotpGuard（stepup-required=true，未绑定放行并告警）与超管保护（id=1 仅超管本人可改） |
| 角色互斥 | RoleMutexPolicy（SEC-011）：默认 SYS_ADMIN↔DATA_AUDITOR 互斥组（aidemo.security.role-mutex-groups 可配，畸形配置 fail-fast）；改绑用户角色/角色组时对目标角色全量集合（含组授予角色）做互斥校验；组授予含超管角色（roleId=1）仅超管本人可授 |
| 消息幂等消费 | SysMessageEventConsumer 消费 RocketMQ topic sys-message-event（monitor/终端告警等）→ 按 dedup_key 规则（ALARM:* / ALERT:* / RESTART:* / ALARM_BATCH:*）生成幂等键 → SysMessageBatchWriter 20ms/64 条微批 INSERT IGNORE 落 sys_message；用户侧仅读写本人消息 |
| 休眠账号禁用任务 | DormantAccountTask（SEC-015，每日 03:40，开关默认关）：扫 last_login_time 超过 dormant-days（默认 90 天）的启用账号 → 批量禁用 + 吊销会话；多实例互斥走 ClusterJobLock.runOnce（common 提供） |
| 分布式任务互斥 | ClusterJobLock.runOnce：Redis SETNX 前置快路径，正确性由 MySQL sys_scheduler_job_slot 唯一索引（job+slot 时间桶）裁决（common cluster 包，Redis 调用 500ms 超时降级） |
| 用户增删改 | 新增/导入：复杂度校验 + BCrypt(10) 落库；update 角色改绑走越权 + 互斥 + step-up；删除/批量删除为逻辑删 + 级联清 sys_user_role/sys_user_role_group + 会话吊销 |
| 部门与配置 | 部门树自关联 parent_id=0 递归构建；Excel 导入走 EasyExcel 模板 + 批量校验；SysConfigService 键白名单 upsert（system.name/version/copyright/logo），Logo 限图片格式，公开键经 is_public=1 免鉴权读取 |

## 5. 数据模型

实体在 com.aidemo.api.admin.entity（POJO，无 @TableName；表映射由 XML SQL 承载）。Mapper XML 实际触达 15 张表，其中 14 张有实体与对应 Mapper；sys_scheduler_job_slot 经 common 的 ClusterJobLock 写入，无实体。字段定义与数据分级统一见 docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121），本文不复制字段。

| 实体类 | Mapper（接口 + XML） | 主要表 | 用途 |
| --- | --- | --- | --- |
| SysUser | SysUserMapper | sys_user | 用户（BCrypt password、SM4 加密 totp_secret、逻辑删） |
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

未覆盖表：monitor_rule（监控域遗留，本模块不使用；已清理 2026-11-22，ADV-118，待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql）与日志库 sys_user_log（归 admin-log）。

## 6. 配置与部署要点

| 项 | 说明 |
| --- | --- |
| 端口 | 8082；无 context-path；网关路由 /api/admin/** → lb://admin-api |
| Nacos | spring.config.import 加载 admin-api.yaml 与 nacos-common.yaml（optional，Nacos 不可用时本地 application.yaml 兜底启动）；注册中心同用 |
| 环境变量 | JWT_SECRET（JWT 签名密钥）与 SM4_KEY（SM4 加密密钥）必须以环境变量注入，未配置或为公开占位值时启动失败；SecurityProperties 刻意不为 jwt.secret/sm4Key 提供 setter，防止 Nacos 占位配置覆盖环境变量。本文只写存在性，不含任何密钥值 |
| 缓存 | spring.cache = RedisCache（menuTree TTL 5m）+ StringRedisTemplate（权限快照/Token/限速） |
| RocketMQ | 审计 Producer 组 admin-api-audit-producer；消费 topic sys-message-event |
| 可观测 | Actuator /actuator/prometheus + Zipkin 全采样 |
| 可执行产物 | spring-boot-maven-plugin 已启用，package 产出可直接 java -jar 的 jar |

## 7. 技术指标

> 以下为设计指标与静态参数，未含压测实测数据；全部数值取自仓库代码常量/配置兜底值与 2026-11-21 盘点，运行时 Nacos 可覆盖项以实际配置为准。

| 指标 | 数值 | 出处 |
| --- | --- | --- |
| Controller / 端点规模 | 13 个 Controller / 79 个端点（用户 19 + 验证码 1 + TOTP 4 + 皮肤 2 + 用户导入 2 + 角色 13 + 角色组 7 + 菜单 7 + 权限点 7 + 部门 6 + 部门导入 2 + 配置 3 + 消息 6） | 本文 §3 接口清单、inventory/admin-api.md |
| 服务端口 | 8082（网关路由 /api/admin/** → lb://admin-api） | api/admin-api/src/main/resources/application.yaml |
| 图形验证码规格 | 4 位字符（排除 0/O/1/l/I 易混淆集）、PNG 120×40、6 条干扰线，key 为 32 位 UUID 串 | api/admin-api/.../service/CaptchaService.java |
| 验证码有效期与防重放 | TTL 120s，一次性销毁（校验不论对错即删）；可经 aidemo.security.captcha-enabled 整体关闭（默认开启） | CaptchaService.java（CAPTCHA_TTL_SECONDS=120） |
| 账号防爆破锁定 | 连续失败 5 次（MAX_LOGIN_FAIL_COUNT）锁定 30 分钟（LOCK_DURATION_MINUTES），Lua 原子 INCR+TTL | api/admin-api/.../service/impl/SysUserServiceImpl.java:69-71 |
| IP 防爆破限速 | 15 分钟固定窗口最多 20 次（MAX_LOGIN_FAIL_PER_IP=20），用户不存在类失败也计入 | SysUserServiceImpl.java:75-77 |
| 密码复杂度 | ≥8 位（≤128），必须含大写/小写/数字/特殊字符（PASSWORD_REGEX） | common/.../util/PasswordValidator.java |
| 密码历史防重复 | 新密码不得与最近 5 次（PASSWORD_HISTORY_SIZE=5）重复，超出自动清理 | SysUserServiceImpl.java:91、SysUserPasswordHistoryMapper.xml |
| 密码有效期策略 | 上次改密超过 90 天（passwordMaxAgeDays=90，0=不启用）→ 快照 mustChangePwd=true 强制改密 | common/.../config/SecurityProperties.java:95 |
| TOTP 规格 | 6 位动态码，30s 步长，校验窗口 ±1 时间步；重放拦截 TTL≈90s（覆盖 ±1 窗口共 3 个 30s 步长） | api/admin-api/.../service/TotpService.java、util/TotpUtil.java |
| TOTP 防爆破 | 30 分钟窗口内失败 5 次（MAX_VERIFY_ATTEMPTS）锁 15 分钟（LOCK_SECONDS=900），成功即清零 | TotpService.java:54-58 |
| 两步登录 preAuthToken | TTL 300s（PRE_AUTH_TTL_SECONDS），一次性换取正式双 Token | TotpService.java:46 |
| Access/Refresh Token 有效期 | Access 代码默认 24h（SecurityProperties expirationMs=86400000，测试配置 4h）、Refresh 7d（REFRESH_TOKEN_EXPIRE_DAYS=7，轮换制） | SecurityProperties.java:133、api/admin-api/.../service/TokenService.java:58 |
| 权限快照 TTL | 7d（PERMISSION_EXPIRE_DAYS=7，与 Refresh 对齐，活跃滑动续期） | TokenService.java:52 |
| 并发会话上限 | 默认 0=不限制；>0 时按 ZSet 登录时间裁剪最旧会话（@Max(100000) 校验） | api/admin-api/.../config/AdminSecurityProperties.java:53-58 |
| 资料编辑凭据 | 改密校验通过后签发 profile:edit:{userId}，TTL 5 分钟；失败计数 15 分钟窗口 | SysUserServiceImpl.java:93-101 |
| 菜单树缓存 | RedisCache menuTree TTL 5 分钟，写操作全清（@CacheEvict） | application.yaml（spring.cache）、SysMenuServiceImpl |
| 用户 Excel 单次导入上限 | 1000 行（MAX_IMPORT_ROWS），超出拒绝并提示分批 | SysUserImportServiceImpl.java:56 |
| 用户导出 | EasyExcel xlsx，勾选或筛选全量（无行数硬上限），列含角色/角色组/部门回填 | SysUserImportServiceImpl.java（export 管道） |
| 站内信微批落库 | 20ms 或 64 条一批（MAX_BATCH_SIZE=64 / FLUSH_INTERVAL_MS=20），INSERT IGNORE 幂等 | api/admin-api/.../consumer/SysMessageBatchWriter.java:51-54 |
| 休眠账号判定 | last_login_time 超 90 天（dormantDays=90，@Min(1)）且 status=1 → 禁用 + 吊销会话；每日 03:40，开关默认关，ClusterJobLock 互斥 | AdminSecurityProperties.java:69、task/DormantAccountTask.java |
| 分页钳制 | DTO 层 pageSize≤200（BasePageQuery），SQL 层 PageBounds 归一化（≤500/≤100000） | common/.../result/BasePageQuery.java、util/PageBounds.java |
| 配置值校验 | 键白名单 4 项，普通文本 ≤500 字符，Logo 限图片 data URI/URL | api/admin-api/.../service/impl/SysConfigServiceImpl.java:30-35 |

## 8. 已知缺口与注意点

| 编号 | 内容 | 影响/建议方向 |
| --- | --- | --- |
| 1 | start-*.bat 启动脚本仍指向 v1 路径（C:\Users\Administrator\IdeaProjects4\ai-demo），v2 多模块目录结构未同步 | v2 环境下按脚本启动会落空；需按 v2 模块路径重写启动脚本 |
| 2 | URL 去ID 改造遗留：含 ID 类参数的 GET 已翻转为 POST body（IdSo），但 /api/admin/user/vo 为未脱敏详情遗留端点，全仓无调用方——已下线（2026-11-22，ADV-117） | 建议评估下线或收敛权限，避免暴露未脱敏出口 |
| 3 | 包名仍为 com.aidemo.api.admin，仅 Maven groupId 为 ai.demo；未见 ai.demo.v2 系包名 | v2 是 v1 的延续迁移（原样平移 + SEC/COD 安全整改注记），如后续做包重构属演进项，不在当前口径内 |
| 4 | monitor_rule 表在 admin 库中存在但本模块不使用（监控域遗留）；sys_user_log 归 admin-log——monitor_rule 已清理（2026-11-22，ADV-118，待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql） | 文档/字典已标注，避免误认归属 |
| 5 | application.yaml 与 v1 逐行一致，运行时行为以 Nacos 远端配置为准 | 排查配置问题需同时核对 Nacos admin-api.yaml / nacos-common.yaml |

## 9. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-21 | 初版（ADV-35，ADV-39 独立验收 PASS WITH NOTES） |
| v1.1 | 2026-11-21 | 新增「技术指标」章节（ADV-41 三分法重构） |

## 10. 事实源

- docs/agents/v1-admin-docs/inventory/admin-api.md（2026-11-21 盘点，主事实源）
- docs/agents/v1-admin-docs/inventory/admin-auth.md、admin-gateway.md、admin-log.md（补充上下文：鉴权链、网关白名单、日志消费链）
- docs/architecture/data/DICTIONARY.md（dict-v1.0.0-20261121，字段定义与数据分级）
- 仓库代码抽查：api/admin-api/pom.xml、api/admin-api/src/main/resources/application.yaml、api/admin-api/src/main/java/com/aidemo/api/admin/UserApiApplication.java、common/src/main/java/com/aidemo/common/config/SecurityProperties.java
- 根 pom.xml 技术栈基线（Spring Boot 4.1.2 / Spring Cloud Alibaba / MyBatis / RocketMQ / Nacos）

