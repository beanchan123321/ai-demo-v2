# ai-demo-v2 数据字典（admin 平台库）

> 字典版本：dict-v1.0.0-20261121 · 登记规范：SPEC-DATA-DICTIONARY（docs/standards/data-warehouse/data-dictionary.md）· 管辖：data_engineer。
> 来源：v1 生产库导出（MySQL 8.4.8，2026-11-21，ADV-13）；覆盖 admin 平台库 17 张表（2026-11-22 ADV-118 判定清理 monitor_rule，清理后 16 张，见 docs/data/cleanup-unused-tables-20261122.sql），日志库 sys_user_log 待接入后补登。
> v1 全库无 FOREIGN KEY，引用关系为经全量孤儿校验的逻辑外键；v2 初始化包见 ops/mysql/init/。
> 重新生成：导出 dict-rows.txt（见尾注）后运行 scripts/gen-dict-md.ps1；治理段由本脚本统一产出。

## 表清单（17 张；2026-11-22 ADV-118 判定清理 monitor_rule，清理后 16 张）

| 表 | 说明 | 列数 |
|---|---|---|
| monitor_rule | 监控规则（监控域遗留表，v2 零业务引用）——**已清理（2026-11-22，待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql）** | 20 |
| sys_config | 系统配置（KV，含 Logo 等公开配置） | 8 |
| sys_dept | 部门（自关联树） | 15 |
| sys_menu | 菜单（自关联树，目录/菜单两级） | 15 |
| sys_message | 站内消息（告警/通知，dedup_key 幂等去重） | 15 |
| sys_permission | 权限点（按钮级 + API 路径授权） | 13 |
| sys_role | 角色 | 12 |
| sys_role_group | 角色组（部门维度角色集合） | 12 |
| sys_role_group_role | 角色组-角色关联 | 3 |
| sys_role_menu | 角色-菜单授权 | 3 |
| sys_role_permission | 角色-权限授权 | 3 |
| sys_scheduler_job_slot | 调度任务占位槽（分布式任务互斥） | 7 |
| sys_user | 用户 | 22 |
| sys_user_password_history | 密码修改历史（防重复密码） | 4 |
| sys_user_role | 用户-角色关联 | 3 |
| sys_user_role_group | 用户-角色组关联（当前未启用） | 3 |
| sys_user_skin_preference | 用户皮肤偏好 | 3 |

## 引用关系（逻辑外键）

| 子表.列 | 引用目标 | 关系说明 |
|---|---|---|
| sys_user.department_id | sys_dept.id | 用户所属部门，NULL=未分配 |
| sys_user_role.user_id | sys_user.id | 用户角色授权 |
| sys_user_role.role_id | sys_role.id | 用户角色授权 |
| sys_role.dept_id | sys_dept.id | 角色归属部门，NULL=平台级 |
| sys_role_menu.role_id | sys_role.id | 角色菜单授权 |
| sys_role_menu.menu_id | sys_menu.id | 角色菜单授权 |
| sys_role_permission.role_id | sys_role.id | 角色权限授权 |
| sys_role_permission.permission_id | sys_permission.id | 角色权限授权 |
| sys_permission.menu_id | sys_menu.id | 权限点挂在哪个菜单，NULL=全局权限 |
| sys_menu.parent_id | sys_menu.id | 菜单树父节点，0=顶级 |
| sys_dept.parent_id | sys_dept.id | 部门树父节点，0=顶级 |
| sys_role_group.dept_id | sys_dept.id | 角色组归属部门，NULL=平台级 |
| sys_role_group_role.group_id | sys_role_group.id | 组内角色 |
| sys_role_group_role.role_id | sys_role.id | 组内角色 |
| sys_user_role_group.user_id | sys_user.id | 用户角色组授权（当前未启用，0 行） |
| sys_user_role_group.group_id | sys_role_group.id | 用户角色组授权（当前未启用，0 行） |
| sys_user_skin_preference.user_id | sys_user.id | 每用户一条皮肤偏好 |
| sys_user_password_history.user_id | sys_user.id | 密码历史 |
| sys_message.user_id | sys_user.id | 消息接收人 |

## 弱引用（未强约束跨对象引用，SPEC-DATA-DICTIONARY-06）

| 字段 | 目标对象 | 语义 | 治理方式 |
|---|---|---|---|
| monitor_rule.datasource_id | v1 BI 域数据源表（admin 库未含该表） | 数据源主键，监控域遗留 | 所在表 monitor_rule 已清理（2026-11-22，ADV-118，待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql），随表失效，无需补强 |
| monitor_rule.agent_id | v1 监控域 agent 表 | 关联 agent 主键 | 所在表已清理（同上，ADV-118），随表失效 |
| sys_message.ref_type + sys_message.ref_id | ALERT_EVENT 等业务对象（多态引用） | ref_id 语义随 ref_type 决定目标表 | 告警事件表在 v2 落地后登记 ref_type→表映射 |
| sys_message.event_id | 重启确认凭证对象 | 重启触发事件 ID（字符串语义关联，非外键） | 字段注释承载语义，随告警域设计补登记 |

## 数据分级标记（SPEC-DATA-SECURITY-01，缺省=内部）

| 表.列 | 级别 | 说明 |
|---|---|---|
| sys_user.password | 敏感 | BCrypt 哈希存储，禁止出参 |
| sys_user.totp_secret | 敏感 | SM4 加密存储 |
| sys_user.username/phone/email | 敏感 | 登录账号与联系方式，出参脱敏 |
| sys_user_password_history.password | 敏感 | BCrypt 哈希 |
| sys_user.real_name/avatar | 内部 | 个人信息，最小化出参 |
| sys_dept.leader/phone/email | 内部 | 联系信息 |
| sys_config.config_value（is_public=1 的键） | 公开 | 登录前免鉴权可读 |

## 孤儿校验（SPEC-DATA-DICTIONARY-03）

上表 19 条逻辑外键于 2026-11-21（ADV-13）经全量孤儿校验；校验 SQL 模板见 .artifacts/mysql-export/gen-dict.sh。v2 运行库接入后按规则-03 复跑并在此登记最近执行结果。

## 字典版本记录

| 日期 | 版本 | 变更 | 批准来源 |
|---|---|---|---|
| 2026-11-22 | dict-v1.1.0-20261122 | 无用表清理判定（ADV-118）：monitor_rule 全仓零业务引用，标注已清理（待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql）；弱引用 monitor_rule.datasource_id/agent_id 随表失效；表数口径清理后 16 张 | Bean 指令「一些没用的表清理掉」（2026-11-22），统筹 ADV-116 |
| 2026-11-21 | dict-v1.0.0-20261121 | v1 导出迁移登记（ADV-13）；补弱引用清单、数据分级标记与版本记录（PROP-20261121-DICT-GOV-01） | Bean 批准，docs/agents/approvals/ADV-12-approved.json |

## 列定义

### monitor_rule — 监控规则（监控域遗留表）【已清理 2026-11-22（ADV-118），待执行 DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql；以下列定义为历史留存，随 DROP 执行后归档】

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — |  |
| name | varchar(100) | 否 | UQ | — |  |
| datasource_id | bigint | 是 |  | — |  |
| datasource_type | varchar(20) | 是 |  | — |  |
| dataset_table_name | varchar(100) | 是 |  | — |  |
| metric_fields_json | text | 是 |  | — |  |
| cron_expression | varchar(50) | 是 |  | — |  |
| enabled | tinyint | 是 |  | 1 |  |
| ai_agent_enabled | tinyint | 是 |  | 0 |  |
| agent_id | bigint | 是 |  | — |  |
| description | varchar(500) | 是 |  | — |  |
| last_run_time | datetime | 是 |  | — |  |
| next_run_time | datetime | 是 |  | — |  |
| error_count | int | 是 |  | 0 |  |
| status | varchar(20) | 是 |  | — |  |
| create_by | varchar(100) | 是 |  | — |  |
| update_by | varchar(100) | 是 |  | — |  |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP |  |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 自动更新 |
| deleted | tinyint | 是 |  | 0 |  |

### sys_config — 系统配置（KV，含 Logo 等公开配置）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键；自增 |
| config_key | varchar(64) | 否 | UQ | — | 配置键（唯一） |
| config_value | mediumtext | 是 |  | — | 配置值（Logo 图片 data URI 可超 500 字符） |
| value_type | varchar(16) | 是 |  | text | 值类型 text/textarea |
| description | varchar(200) | 是 |  | — | 说明 |
| is_public | tinyint | 是 |  | 1 | 是否公开（1=登录前免鉴权可读） |
| update_by | bigint | 是 |  | — | 更新人 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### sys_dept — 部门（自关联树）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID |
| dept_code | varchar(50) | 是 |  | — | 部门编码 |
| parent_id | bigint | 是 | IDX | 0 | 父部门ID (0表示顶级部门) |
| name | varchar(100) | 否 |  | — | 部门名称 |
| sort_order | int | 是 |  | 0 | 排序 |
| leader | varchar(50) | 是 |  | — | 负责人 |
| phone | varchar(20) | 是 |  | — | 联系电话 |
| email | varchar(100) | 是 |  | — | 邮箱 |
| dept_type | varchar(50) | 是 |  | — | 部门类型 |
| status | tinyint(1) | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| deleted | tinyint(1) | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |

### sys_menu — 菜单（自关联树，目录/菜单两级）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID (雪花ID) |
| parent_id | bigint | 是 | IDX | — | 父菜单ID |
| menu_name | varchar(50) | 否 |  | — | 菜单名称 |
| menu_type | tinyint(1) | 是 |  | 0 | 菜单类型 (0:目录, 1:菜单) |
| path | varchar(255) | 是 |  | — | 路由路径 |
| component | varchar(255) | 是 |  | — | 组件路径 |
| icon | varchar(100) | 是 |  | — | 图标 |
| sort_order | int | 是 |  | 0 | 排序 |
| status | tinyint(1) | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| visible | tinyint(1) | 是 |  | 1 | 是否可见 (0:隐藏, 1:显示) |
| deleted | tinyint(1) | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |

### sys_message — 站内消息（告警/通知，dedup_key 幂等去重）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — |  |
| user_id | bigint | 否 | IDX | — |  |
| title | varchar(200) | 否 |  | — |  |
| content | text | 是 |  | — |  |
| msg_type | varchar(32) | 否 |  | NOTICE | ALARM=监控告警, NOTICE=通知 |
| level | varchar(16) | 是 |  | INFO | INFO/WARN/HIGH |
| source | varchar(64) | 是 |  | — | 来源系统，如 monitor-service |
| ref_type | varchar(32) | 是 |  | — | 关联对象类型，如 ALERT_EVENT |
| ref_id | bigint | 是 |  | — |  |
| event_id | varchar(64) | 是 |  | — | 重启触发事件ID（关联最新待确认凭证，旧消息不再显示重启按钮） |
| dedup_key | varchar(128) | 否 | IDX | — | 幂等键：ALARM:<alarmId> / RESTART:<eventId> / LEGACY:<id> |
| read_flag | tinyint | 否 |  | 0 |  |
| read_time | datetime | 是 |  | — |  |
| expire_time | datetime | 是 |  | — | 过期时间（手动重启确认时效截止；为空=不限制） |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP |  |

### sys_permission — 权限点（按钮级 + API 路径授权）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID (雪花ID) |
| menu_id | bigint | 是 | IDX | — | 所属菜单ID |
| perm_name | varchar(50) | 否 |  | — | 权限名称 |
| perm_code | varchar(100) | 否 |  | — | 权限编码 (如 user:add, user:edit) |
| perm_type | tinyint(1) | 否 |  | — | 权限类型 (0:页面权限, 1:按钮权限) |
| api_path | text | 是 |  | — | API请求路径 |
| description | varchar(500) | 是 |  | — | 权限描述 |
| status | tinyint(1) | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| deleted | tinyint(1) | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |

### sys_role — 角色

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID (雪花ID) |
| role_name | varchar(50) | 否 |  | — | 角色名称 |
| role_code | varchar(50) | 否 | UQ | — | 角色编码 |
| description | varchar(500) | 是 |  | — | 角色描述 |
| dept_id | bigint | 是 |  | — | 所属单位ID（关联sys_dept，NULL=通用） |
| sort_order | int | 是 |  | 0 | 排序 |
| status | tinyint(1) | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| deleted | tinyint(1) | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |

### sys_role_group — 角色组（部门维度角色集合）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID (雪花ID) |
| group_name | varchar(50) | 否 | IDX | — | 角色组名称 |
| group_code | varchar(50) | 是 |  | — | 角色组编码 |
| description | varchar(500) | 是 |  | — | 描述 |
| dept_id | bigint | 是 | IDX | — | 所属单位ID（关联sys_dept，NULL=通用） |
| sort_order | int | 是 |  | 0 | 排序 |
| status | tinyint | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| deleted | tinyint | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | — | 更新时间 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |

### sys_role_group_role — 角色组-角色关联

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 自增主键；自增 |
| group_id | bigint | 否 | IDX | — | 角色组ID |
| role_id | bigint | 否 | IDX | — | 角色ID |

### sys_role_menu — 角色-菜单授权

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID |
| role_id | bigint | 否 | IDX | — | 角色ID |
| menu_id | bigint | 否 |  | — | 菜单ID |

### sys_role_permission — 角色-权限授权

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID |
| role_id | bigint | 否 | IDX | — | 角色ID |
| permission_id | bigint | 否 |  | — | 权限ID |

### sys_scheduler_job_slot — 调度任务占位槽（分布式任务互斥）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键；自增 |
| job_name | varchar(128) | 否 | IDX | — | 任务标识 |
| slot_key | varchar(64) | 否 |  | — | 时间桶，如 202610221905 |
| node | varchar(160) | 否 |  | — | 抢占节点 hostname:pid |
| status | varchar(16) | 否 |  | RUNNING | RUNNING/DONE |
| acquired_time | datetime(3) | 否 |  | — | 抢占时间 |
| expire_time | datetime(3) | 否 |  | — | 失效时间，过期后可重新抢占 |

### sys_user — 用户

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID (雪花ID) |
| username | varchar(50) | 否 | UQ | — | 用户名(登录账号) |
| password | varchar(255) | 否 |  | — | 密码(加密存储) |
| real_name | varchar(50) | 是 |  | — | 真实姓名 |
| phone | varchar(20) | 是 | IDX | — | 手机号 |
| email | varchar(100) | 是 | IDX | — | 邮箱 |
| avatar | varchar(255) | 是 |  | — | 头像 |
| gender | tinyint(1) | 是 |  | 0 | 性别 (0:未知, 1:男, 2:女) |
| department_id | bigint | 是 |  | — | 部门ID |
| post | varchar(50) | 是 |  | — | 岗位 |
| status | tinyint(1) | 是 |  | 1 | 状态 (0:禁用, 1:正常) |
| last_login_time | datetime | 是 |  | — | 最后登录时间 |
| pwd_reset_time | datetime | 是 |  | — | 密码修改时间(NULL=初始密码未修改,登录后需强制修改) |
| last_login_ip | varchar(50) | 是 |  | — | 最后登录IP |
| deleted | tinyint(1) | 是 |  | 0 | 逻辑删除 (0:未删除, 1:已删除) |
| create_time | datetime | 否 | IDX | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人ID |
| update_by | bigint | 是 |  | — | 更新人ID |
| guide_completed_time | datetime | 是 |  | — | 新人引导完成时间(NULL=未完成，首页自动弹出引导) |
| totp_secret | varchar(256) | 是 |  | — | TOTP双因素密钥(SM4加密) |
| totp_enabled | tinyint | 是 |  | 0 | TOTP是否启用(0=否,1=是) |

### sys_user_password_history — 密码修改历史（防重复密码）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| user_id | bigint | 否 | IDX | — | 用户ID |
| password | varchar(100) | 否 |  | — | BCrypt哈希 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 使用时间 |

### sys_user_role — 用户-角色关联

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键ID |
| user_id | bigint | 否 | IDX | — | 用户ID |
| role_id | bigint | 否 |  | — | 角色ID |

### sys_user_role_group — 用户-角色组关联（当前未启用）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | PK | — | 自增主键；自增 |
| user_id | bigint | 否 | IDX | — | 用户ID |
| group_id | bigint | 否 | IDX | — | 角色组ID |

### sys_user_skin_preference — 用户皮肤偏好

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|
| user_id | bigint | 否 | PK | — | 用户ID（主键，一人一条） |
| skin_id | varchar(32) | 否 |  | national-green | 皮肤ID（national-green/ocean-blue/dark） |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

## 数据质量审计（导出时点）

v1 库历史数据瑕疵（已从种子剔除，.artifacts/mysql-export/ 全量归档保留原貌）：

1. sys_user_role 2 行 user_id=373351612644589600：JS 数字精度损坏（真实用户 test 为 …589568），剔除。
2. sys_role_menu 17 行 menu_id 指向已删除菜单（122/851/958-971/982-984），剔除。
3. sys_permission 1 行 id=376574000000000019 menu_id=962 指向已删菜单：种子中置 NULL（列可空，权限仍生效）。
4. sys_user_password_history 12 行 user_id 指向已删用户：运行数据，不入种子。

种子行数（与源库精确对账）：dept 26 / role 11 / menu 56 / permission 226 / role_menu 195 / role_permission 1028 / user 21 / user_role 17 / config 4 / role_group 1 / role_group_role 2 / job_slot 2。

## 初始化包用法（ops/mysql/init/）

```bash
# 空库初始化（顺序执行；01/02 不含 CREATE DATABASE，先建库并连接到目标库）
mysql -u<user> -p <db> < ops/mysql/init/01-schema.sql      # 平台库 17 张表（无 bak 遗留表）
mysql -u<user> -p <db> < ops/mysql/init/02-seed-core.sql   # 核心种子（用户/角色/菜单/权限/授权/配置）
mysql -u<user> -p <logdb> < ops/mysql/init/03-log-schema.sql  # 日志库 sys_user_log（6 张表，仅结构）
```

## 附：dict-rows.txt 重新导出

```bash
# 用 information_schema 导出列元数据（TSV：表|列|类型|可空|键|默认|注释|extra）
# 中文注释需 --default-character-set=utf8mb4；分隔符用 CONCAT + 0x7C(=|)，注释内的 | 替换为 /(0x2F)
# SQL 主体见 .artifacts/mysql-export/gen-dict.sh（ADV-13 会话已验证），导出后 docker cp 到本地
docker cp ai-mysql:/tmp/dict-rows.txt .artifacts/mysql-export/dict-rows.txt
```
