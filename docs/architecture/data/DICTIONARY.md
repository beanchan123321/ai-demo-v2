# ai-demo-v2 数据字典（全项目 SSOT，按微服务分库）

> 字典版本：dict-v1.2.3-20261204 · 登记规范：SPEC-DATA-DICTIONARY（docs/standards/data-warehouse/data-dictionary.md）· 管辖：data_engineer。
> 覆盖范围（2026-11-28 ADV-141 拆库口径）：admin 平台库 sys_user 17 表、日志库 sys_user_log 6 表（历史段落）、监控库 monitor_db 7 表、知识库 kb_service 12 表（含 Flyway 历史表）、AI 网关库 ai_gateway 4 表、数仓 data_warehouse 13 表、BI data_bi 13 表（运行库实建）。
> 每个微服务库独立 MySQL Schema，跨库不共享表；数据库变更须走 docs/diagrams/db-er.drawio 与 Notion 同步闭环（见 .agent/rules/db-schema-sync.md）。
> v1 全库无 FOREIGN KEY，引用关系为经全量孤儿校验的逻辑外键；v2 初始化包见 ops/mysql/init/。
> 全库 ER 关系图：docs/diagrams/db-er.drawio（46 实体 / 38 条逻辑外键，Draw.io 分域布局，dot 自动排版，覆盖 admin/日志/监控/知识库/AI 网关五域）；dw 数据仓与 bi 可视化两域以本字典 Mermaid 速览为准。
> 重新生成：导出 dict-rows.txt（见尾注）后运行 scripts/gen-dict-md.ps1；治理段由本脚本统一产出。

## 表清单（admin 平台库 sys_user，17 张）

| 表 | 说明 | 列数 |
|---|---|---|
| sys_config | 系统配置（KV，含 Logo 等公开配置） | 8 |
| sys_micro_app | 微应用注册中心（前端微前端清单，微服务管理页数据源） | 14 |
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

## 引用关系（逻辑外键，admin 平台库 sys_user）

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

## admin 域 ER 速览（Mermaid，完整版见 docs/diagrams/db-er.drawio）

```mermaid
erDiagram
    sys_user ||--o{ sys_user_role : "user_id"
    sys_role ||--o{ sys_user_role : "role_id"
    sys_user }o--|| sys_dept : "department_id"
    sys_role }o--|| sys_dept : "dept_id"
    sys_role ||--o{ sys_role_menu : "role_id"
    sys_menu ||--o{ sys_role_menu : "menu_id"
    sys_role ||--o{ sys_role_permission : "role_id"
    sys_permission ||--o{ sys_role_permission : "permission_id"
    sys_permission }o--|| sys_menu : "menu_id"
    sys_menu ||--o{ sys_menu : "parent_id"
    sys_dept ||--o{ sys_dept : "parent_id"
    sys_role_group }o--|| sys_dept : "dept_id"
    sys_role_group ||--o{ sys_role_group_role : "group_id"
    sys_role ||--o{ sys_role_group_role : "role_id"
    sys_user ||--o{ sys_user_role_group : "user_id"
    sys_role_group ||--o{ sys_user_role_group : "group_id"
    sys_user ||--o{ sys_user_skin_preference : "user_id"
    sys_user ||--o{ sys_user_password_history : "user_id"
    sys_user ||--o{ sys_message : "user_id"
```

## 弱引用（未强约束跨对象引用，SPEC-DATA-DICTIONARY-06）

| 字段 | 目标对象 | 语义 | 治理方式 |
|---|---|---|---|
| monitor_db.monitor_rule.datasource_id | data_warehouse.dw_datasource.id（跨库） | 数据源主键（DATASET 型规则可空） | 跨库逻辑外键，ER 图虚线连线 |
| monitor_db.monitor_rule.agent_id | v1 监控域 agent 表（已废弃） | 关联 agent 主键，v2 不写入 | 历史遗留，随监控域 v2 设计评估 |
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
| 2026-11-21 | dict-v1.0.0-20261121 | v1 导出迁移登记（ADV-13）；补弱引用清单、数据分级标记与版本记录（PROP-20261121-DICT-GOV-01） | Bean 批准，docs/agents/approvals/ADV-12-approved.json |
| 2026-11-28 | dict-v1.2.0-20261128 | ADV-141 微服务拆库：monitor_rule 迁出 sys_user 至 monitor_db（sys_user 17 表，sys_micro_app 补登；init/01 清理 monitor_rule 遗留块）；新增 monitor_db/kb_service/ai_gateway 三域段及各域引用关系与 Mermaid 速览；ER 图 docs/diagrams/db-er.drawio 定稿（46 表 / 38 条逻辑外键，Draw.io 分域，Graphviz dot 排版） | Bean 指令（数据库拆开按微服务、知识库和 AI 网关专用库、四步闭环） |
| 2026-11-28 | dict-v1.2.1-20261128 | ADV-143：补齐 init 基线 12-data-bi.sql / 13-data-warehouse.sql（运行库 mysqldump 导出，各 15 张含 Flyway 历史与 job_slot）；bi 域 3 张登记未建表（bi_field_permission / bi_meeting_board_setting / bi_row_permission）标注「运行库未建，登记保留」；04-users.sh 补 ai_user_log DDL 权限与 ai_user 对 data_bi / data_warehouse 授权；注明 07-demo-data 与 12/13 字典序顺序缺口 | Bean 指令（表放错库治理、init 基线补齐、程序连对库） |
| 2026-11-28 | dict-v1.2.2-20261128 | ADV-143 清理批次：删除 bi 域 3 张废弃功能残留登记（bi_field_permission / bi_meeting_board_setting / bi_row_permission；ADV-131/132/135 已删功能，代码零引用、运行库未建、ER 图无此表）；补 dw/bi 两域 Mermaid erDiagram 速览；init 基线路径引用修正为 06a/06b；ER 图注记澄清为五域实际覆盖口径（46 实体 / 38 条逻辑外键） | Bean 确认（废弃功能登记清理，随 ADV-143 治理收尾） |
| 2026-12-04 | dict-v1.2.3-20261204 | ADV-190：物理移除 data_warehouse 语义数据集 `2026120300000001001`、其字段与 AI 元数据、空分组 `2026120300000001000` 及刷新登记 `2026120300000001010`；Notion 字典索引更新；保留 Doris DWD、SeaTunnel CDC 与清洗 SQL；ER 图无该元数据实体变更 | Bean 指令「不用备份，直接清理」；Jira ADV-190 |

## 列定义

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

### sys_micro_app — 微应用注册中心（前端微前端清单，微服务管理页数据源）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| app_code | varchar(32) | 否 | UQ | — | 微应用唯一标识，与 vite base 一致 |
| app_name | varchar(32) | 否 |  | — | 应用名称 |
| entry_url | varchar(200) | 否 |  | — | 远程入口 /micro/<appCode>/remoteEntry.js |
| route_prefix | varchar(32) | 否 |  | — | 路由前缀，如 /bi |
| version | varchar(16) | 否 |  | 1.0.0 | 语义化版本 |
| description | varchar(200) | 是 |  | — | 能力描述 |
| sort_order | int | 否 |  | 0 | 排序，越小越前 |
| status | tinyint(1) | 否 |  | 1 | 状态 1 启用 0 停用 |
| deleted | tinyint(1) | 否 |  | 0 | 逻辑删除 0 正常 1 已删 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| create_by | bigint | 是 |  | — | 创建人 |
| update_by | bigint | 是 |  | — | 更新人 |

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

> 注：本脚本产出仅覆盖 admin 段；DICTIONARY.md 尾部「数据仓与 BI 域字典」为静态维护段（dw/bi 表来自 V1 DDL 迁移基线，非在线导出），由 data_engineer 手工维护，重生成不触及。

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

ADV-141 拆库后（2026-11-28）完整初始化序列（docker-entrypoint 字典序自动执行，手动初始化按同顺序）：

```bash
# 00-nacos.sql → nacos_config
# 01-schema.sql → sys_user 平台库（17 表，admin-api 域）
# 02-seed-core.sql → sys_user 种子
# 03-log-schema.sql → sys_user_log（6 表）
# 04-users.sh → 各库专用账号（ai_user_log / nacos / ai_user_monitor / ai_kb_user / ai_gw_user）+ ai_user 对 data_bi / data_warehouse 授权
# 05-monitor.sql → monitor_db（7 表，monitor-service 域；CREATE DATABASE 由脚本执行）
# 06-micro-app.sql → sys_user 补建 sys_micro_app
# 07-demo-data.sql → monitor_db（监控演示数据）+ data_warehouse / data_bi（跨库演示数据）
# 08-menu-governance.sql → sys_user 菜单治理
# 09-kb-menu-seed.sql → sys_user 知识库菜单
# 10-kb-service.sql → kb_service（12 表含 Flyway 历史，kb-service 域）
# 11-ai-gateway.sql → ai_gateway（4 表，ai-gateway-service 域）
# 06a-data-bi.sql → data_bi（13 张 bi_* + Flyway 历史 + job_slot，ADV-143 补齐，运行库导出；06a/06b 先于 07-demo-data 执行）
# 06b-data-warehouse.sql → data_warehouse（13 张 dw_* + Flyway 历史 + job_slot，ADV-143 补齐，运行库导出）
```

> ⚠️ 顺序缺口注记（ADV-143）：docker-entrypoint 按文件名字典序执行，07-demo-data.sql 的 data_warehouse / data_bi 跨库种子 INSERT 依赖 12 / 13 号建库脚本先执行，但字典序 07 < 12 < 13 存在缺口。全新空库初始化时请按「12 → 13 → 07」手动顺序执行；后续如重建镜像可把 07 重命名为 14-demo-data.sql 修正字典序（属 ops 写域，待主控裁决）。

## 附：dict-rows.txt 重新导出

```bash
# 用 information_schema 导出列元数据（TSV：表|列|类型|可空|键|默认|注释|extra）
# 中文注释需 --default-character-set=utf8mb4；分隔符用 CONCAT + 0x7C(=|)，注释内的 | 替换为 /(0x2F)
# SQL 主体见 .artifacts/mysql-export/gen-dict.sh（ADV-13 会话已验证），导出后 docker cp 到本地
docker cp ai-mysql:/tmp/dict-rows.txt .artifacts/mysql-export/dict-rows.txt
```

<!-- STATIC-SECTION-START: dw-bi -->
---

# 数据仓与 BI 域字典（静态维护段）

> 来源：V1 生产库 DDL 迁移基线（2026-11-22），非在线导出。表清单取 V1 DDL 迁移链终态：mysql/init/zz-add-data-bi.sql（bi_* 基线）、migration/migrate-bi-to-warehouse.sql + migrate-materialized-table.sql + add-dw-* / add-bi-* / sync-restart-batch-20261022 / v6.1 / v6.3 / v6.4 / ai_data_intelligence / b2-c3 / zz-100 / 20261113-a2-drop-legacy-bi-tables（v1 仓库 mysql/ 目录）；实体类辅助核对（BiChartView 等）。
> 本章节为静态维护段：scripts/gen-dict-md.ps1 只再生 admin 段（表清单/引用关系/列定义/数据质量审计），本段不进脚本管道，dw/bi 表不来自在线导出 dict-rows.txt；结构变更由 data_engineer 按 DDL 迁移链手工维护（先改本段再改实现，SPEC-DATA-WAREHOUSE-14）；脚本重生成时按 STATIC-SECTION-START 标记原样保留本段。分层/血缘/同步/指标见 docs/architecture/data/dw-bi-migration/（MODEL/SYNC/METRIC）。
> 覆盖：data_warehouse 13 张 dw_* 表 + data_bi 16 张 bi_* 表，共 29 张。dw_* 为元数据表数量；ADV-190 已从目录移除等保审计语义数据集及专属刷新登记，Doris DWD 表仍保留。旧表 bi_datasource / bi_dataset_group / bi_dataset_table / bi_dataset_field 已被 20261113-a2-drop-legacy-bi-tables.sql 删除，不登记。
> 两库均无 FOREIGN KEY，下列引用关系均为经代码与孤儿校验确认的逻辑外键（SPEC-DATA-DICTIONARY-06）。

## dw 数据仓域（data_warehouse 库，13 张）

> init 基线：ops/mysql/init/06b-data-warehouse.sql（ADV-143 由运行库 mysqldump 导出，与运行库一致）。
| 表 | 说明 | 列数 |
|---|---|---|
| dw_datasource | 数据源配置（连接信息 JSON，配置加密存储） | 12 |
| dw_dataset_group | 数据集分组（树形） | 8 |
| dw_dataset_table | 数据集定义（db/sql/api，Doris 物化绑定） | 12 |
| dw_dataset_field | 数据集字段元数据（含计算字段/长度/主键标记） | 13 |
| dw_dataset_digest | 数据集 AI 摘要（每集一条） | 9 |
| dw_dataset_field_meta | 字段扩展元数据（显示名/枚举/敏感标记/语义角色） | 12 |
| dw_dataset_recommend | 数据集 AI 查询推荐（每集一条） | 9 |
| dw_dataset_join | 数据集多表 JOIN 配置 | 10 |
| dw_published_api | 数据集发布 API（token 摘要存储） | 13 |
| dw_materialized_table | Doris 物化表刷新配置 | 9 |
| dw_seatunnel_job | SeaTunnel 作业执行记录 | 12 |
| dw_sync_restart_batch | CDC 批量重启批次进度（多实例共享） | 13 |
| dw_sync_task | 同步任务（CDC/批量，水位与作业 ID 登记） | 19 |

```mermaid
erDiagram
    dw_dataset_group ||--o{ dw_dataset_table : "group_id"
    dw_datasource ||--o{ dw_dataset_table : "datasource_id"
    dw_dataset_table ||--o{ dw_dataset_field : "table_id"
    dw_dataset_table ||--o{ dw_dataset_digest : "dataset_id"
    dw_dataset_table ||--o{ dw_dataset_field_meta : "dataset_id"
    dw_dataset_table ||--o{ dw_dataset_recommend : "dataset_id"
    dw_dataset_table ||--o{ dw_dataset_join : "dataset_id"
    dw_dataset_table ||--o{ dw_dataset_join : "join_dataset_id"
    dw_dataset_table ||--o{ dw_published_api : "dataset_id"
    dw_datasource ||--o{ dw_sync_task : "source_datasource_id"
    dw_sync_task ||--o{ dw_sync_restart_batch : "active_task_id"
```

## bi 可视化域（data_bi 库，13 张运行库实建）

> init 基线：ops/mysql/init/06a-data-bi.sql（ADV-143 由运行库 mysqldump 导出，与运行库一致）。

| 表 | 说明 | 列数 |
|---|---|---|
| bi_chart_view | 图表视图（轴/样式/过滤/联动/下钻/高级配置） | 23 |
| bi_panel_design | 大屏组件布局 | 8 |
| bi_panel_filter | 大屏过滤组件 | 13 |
| bi_panel_group | 大屏/仪表板定义（草稿主行） | 17 |
| bi_panel_home_scope | 驾驶舱首页作用域绑定 | 8 |
| bi_panel_link | 大屏公开链接（token 唯一，含上下文快照） | 9 |
| bi_panel_publish_target | 大屏发布目标（角色/角色组） | 5 |
| bi_panel_publish_user | 大屏发布用户授权 | 3 |
| bi_panel_published | 大屏发布冻结内容（查看端读此表） | 5 |
| bi_panel_share | 大屏分享配置（user/role） | 5 |
| bi_panel_template | 大屏模板（含图表配置 JSON） | 10 |
| bi_template_usage | 模板使用记录 | 7 |
| bi_user_favorite | 用户收藏（panel/dataset） | 5 |

```mermaid
erDiagram
    bi_panel_group ||--o{ bi_chart_view : "panel_id"
    dw_dataset_table ||--o{ bi_chart_view : "table_id"
    bi_panel_group ||--o{ bi_panel_design : "panel_id"
    bi_panel_group ||--o{ bi_panel_filter : "panel_id"
    dw_dataset_table ||--o{ bi_panel_filter : "dataset_id"
    bi_panel_group ||--o{ bi_panel_link : "panel_id"
    bi_panel_group ||--o{ bi_panel_published : "panel_id"
    bi_panel_group ||--o{ bi_panel_share : "panel_id"
    bi_panel_group ||--o{ bi_panel_publish_user : "panel_id"
    bi_panel_group ||--o{ bi_panel_publish_target : "panel_id"
    bi_panel_group ||--o{ bi_panel_home_scope : "panel_id"
    bi_panel_template ||--o{ bi_template_usage : "template_id"
    bi_panel_group ||--o{ bi_template_usage : "panel_id"
```

## 引用关系（逻辑外键，dw/bi 域）

| 子表.列 | 引用目标 | 关系说明 |
|---|---|---|
| dw_dataset_table.group_id | dw_dataset_group.id | 数据集归属分组 |
| dw_dataset_table.datasource_id | dw_datasource.id | 数据集数据源，db 型必填 |
| dw_dataset_table.doris_table | dw_materialized_table.table_name / Doris mat_* | 按名弱绑定（doris_sync=1 时） |
| dw_dataset_field.table_id | dw_dataset_table.id | 字段归属数据集 |
| dw_dataset_digest.dataset_id | dw_dataset_table.id | 数据集摘要，每集一条 |
| dw_dataset_field_meta.dataset_id | dw_dataset_table.id | 字段扩展元数据 |
| dw_dataset_recommend.dataset_id | dw_dataset_table.id | 查询推荐，每集一条 |
| dw_dataset_join.dataset_id | dw_dataset_table.id | 主数据集（左表） |
| dw_dataset_join.join_dataset_id | dw_dataset_table.id | 关联数据集（右表） |
| dw_published_api.dataset_id | dw_dataset_table.id | 发布 API 的源数据集 |
| dw_sync_task.source_datasource_id | dw_datasource.id | 同步任务源数据源 |
| dw_sync_restart_batch.active_task_id | dw_sync_task.id | 批次当前处理任务，可空 |
| bi_chart_view.panel_id | bi_panel_group.id | 图表归属大屏 |
| bi_chart_view.table_id | dw_dataset_table.id | 图表数据集绑定，跨库可空 |
| bi_panel_design.panel_id | bi_panel_group.id | 组件布局归属大屏 |
| bi_panel_filter.panel_id | bi_panel_group.id | 过滤组件归属大屏 |
| bi_panel_filter.dataset_id | dw_dataset_table.id | 过滤组件绑定数据集，可空 |
| bi_panel_link.panel_id | bi_panel_group.id | 公开链接归属大屏，每屏一条 |
| bi_panel_published.panel_id | bi_panel_group.id | 发布冻结内容，每屏一条 |
| bi_panel_share.panel_id | bi_panel_group.id | 分享目标归属大屏 |
| bi_panel_publish_user.panel_id | bi_panel_group.id | 指定用户发布授权 |
| bi_panel_publish_target.panel_id | bi_panel_group.id | 指定角色/角色组发布授权 |
| bi_panel_home_scope.panel_id | bi_panel_group.id | 作用域首页大屏 |
| bi_template_usage.template_id | bi_panel_template.id | 使用记录归属模板 |
| bi_template_usage.panel_id | bi_panel_group.id | 模板生成的大屏 |

## 多态引用（target_type/scope_type 决定目标表）

| 字段组 | 取值与目标 | 使用表 |
|---|---|---|
| target_type + target_id | user→sys_user.id；role→sys_role.id | bi_panel_share |
| target_type + target_id | ROLE→sys_role.id；ROLE_GROUP→sys_role_group.id | bi_panel_publish_target |
| target_type + target_id | panel→bi_panel_group.id；dataset→dw_dataset_table.id | bi_user_favorite |
| scope_type + scope_id | USER→sys_user.id；ROLE_GROUP→sys_role_group.id | bi_panel_home_scope |

## 弱引用（跨引擎/按名绑定，SPEC-DATA-DICTIONARY-06）

| 字段 | 目标对象 | 语义 | 治理方式 |
|---|---|---|---|
| dw_materialized_table.refresh_sql | Doris ods/mat 表 | 刷新 SQL 内按库.表名引用，无库内约束 | 改 Doris 表结构前先核 refresh_sql 引用，物化链路变更走 SYNC.md 流程 |
| dw_dataset_table.info | 源库/Doris 实体 | SQL/db 型数据集按 info JSON 引用源对象 | 字段提取失败或源对象删除时同步停用数据集 |
| dw_sync_task.target_table | Doris {target}_cdc_data | 同步目标表按名派生 | 停作业后核验目标表零写入再改名/删表 |

## 数据分级标记（SPEC-DATA-SECURITY-01，缺省=内部）

| 表.列 | 级别 | 说明 |
|---|---|---|
| dw_datasource.configuration | 敏感 | 连接配置 JSON，含加密凭据，出参剥离凭据 |
| dw_published_api.token | 敏感 | 历史令牌（B2-C3 起废弃，仅存量兼容） |
| dw_published_api.token_salt | 敏感 | 令牌盐 |
| dw_published_api.token_hash | 内部 | 令牌摘要 SHA-256(salt+明文)，可存 |
| bi_panel_link.pwd | 敏感 | 分享密码 BCrypt 哈希 |
| bi_panel_link.context_snapshot | 内部 | 创建人上下文快照（用户/部门参数），不外传 |
| dw_dataset_field_meta.is_sensitive | 内部 | 敏感字段标记位 |
| bi_panel_template.panel_data / charts / snapshot | 内部 | 大屏配置与快照，出参最小化 |

## 版本记录（dw/bi 域）

| 日期 | 变更 | 来源 |
|---|---|---|
| 2026-11-22 | 新增本章节：登记 data_warehouse 13 张 dw_* + data_bi 16 张 bi_* 表（V1 DDL 迁移链终态，非在线导出）；补引用关系/多态引用/弱引用/数据分级标记 | Bean 2026-11-22 指令（Doris/SeaTunnel 沿用 + 数据字典处理好），ADV-86 |
| 2026-11-28 | ADV-143：init 基线补齐 12-data-bi.sql / 13-data-warehouse.sql（运行库导出，各 15 张）；bi 域 3 张登记未建表标注；覆盖范围行同步改「13 表实建 + 3 登记保留」 | Bean 指令（表放错库治理、init 基线补齐） |
| 2026-12-04 | ADV-190：物理移除目录型数据集 `2026120300000001001`、其专属空分组和 `dwd_admin_audit_log` 刷新登记；BI/本体/监控关联为 0；Doris DWD、CDC 与清洗链路保留；ER 图无该语义数据集节点 | Bean 指令「不用备份，直接清理」 |
| 2026-11-28 | ADV-143：删除 bi_field_permission / bi_meeting_board_setting / bi_row_permission 三张废弃功能残留登记（ADV-131/132 移除会议看板、ADV-135 移除 BI 行/列级权限，代码零引用、运行库未建、ER 图无此表）；补 dw/bi 两域 Mermaid erDiagram 速览；init 基线路径引用修正为 06a/06b；ER 图注记改为五域实际覆盖口径（46 实体 / 38 边） | Bean 确认（废弃功能随删除清理字典登记） |

## 列定义

### dw_datasource — 数据源配置（连接信息 JSON，配置加密存储）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(100) | 否 | UQ(name,type,deleted) | — | 数据源名称 |
| description | varchar(1000) | 是 |  | — | 描述 |
| type | varchar(20) | 否 | UQ(name,type,deleted) | — | 类型：mysql / api |
| configuration | json | 否 |  | — | 连接配置（JSON，凭据加密） |
| status | varchar(20) | 是 |  | unknown | 状态：success/error/unknown |
| version | varchar(100) | 是 |  | 0 | 数据库版本 |
| create_by | varchar(50) | 是 |  | — | 创建人用户名 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| deleted | tinyint | 是 | UQ(name,type,deleted) | 0 | 删除标记 0=正常 1=已删除 |

### dw_dataset_group — 数据集分组（树形）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(100) | 否 |  | — | 分组名称 |
| pid | bigint | 是 |  | 0 | 父级ID，0=根 |
| level | int | 是 |  | 0 | 层级 |
| type | varchar(20) | 是 |  | group | group=文件夹 |
| create_by | varchar(50) | 是 |  | — | 创建人用户名 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_dataset_table — 数据集定义（db/sql/api，Doris 物化绑定）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(100) | 否 | UQ(name,group_id,deleted) | — | 数据集名称 |
| group_id | bigint | 是 |  | — | 所属分组ID |
| datasource_id | bigint | 是 |  | — | 关联数据源ID |
| type | varchar(10) | 否 |  | — | 类型：db / sql / api |
| info | json | 是 |  | — | 表名/SQL/API 配置（JSON） |
| doris_sync | tinyint | 是 |  | 0 | 是否同步到 Doris |
| doris_table | varchar(200) | 是 |  | — | Doris 对应表名（物化绑定） |
| deleted | tinyint | 是 | UQ(name,group_id,deleted) | 0 | 删除标记 |
| create_by | varchar(50) | 是 |  | — | 创建人用户名 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_dataset_field — 数据集字段元数据（含计算字段/长度/主键标记）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| table_id | bigint | 否 | IDX | — | 所属数据集ID |
| origin_name | varchar(200) | 是 |  | — | 原始列名（计算字段存表达式） |
| name | varchar(200) | 是 |  | — | 显示名称 |
| group_type | varchar(10) | 是 |  | — | d=维度，q=度量 |
| type | varchar(50) | 是 |  | — | 原始数据类型 |
| de_type | varchar(10) | 是 |  | 0 | 0=text，1=date，2=int，3=float |
| checked | tinyint | 是 |  | 1 | 是否启用 |
| column_index | int | 是 |  | — | 列顺序 |
| ext_field | tinyint | 否 |  | 0 | 0=物理字段 1=计算字段 |
| field_length | int | 是 |  | — | 字段长度（文本类超长截断，NULL=不限制） |
| is_primary | tinyint | 是 |  | 0 | 主键标记（1=主键，每表至多一个） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |

### dw_dataset_digest — 数据集 AI 摘要（每集一条）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| dataset_id | bigint | 否 | UQ | — | 关联 dw_dataset_table.id |
| summary | text | 否 |  | — | 自然语言描述：数据内容、规模、维度、用途 |
| row_count_estimate | bigint | 是 |  | 0 | 估计行数 |
| time_range | varchar(100) | 是 |  | — | 数据时间范围 |
| update_frequency | varchar(50) | 是 |  | — | 更新频率：real-time/60s/daily/manual |
| data_domain | varchar(100) | 是 |  | — | 数据域：knowledge/user/log/analytics |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_dataset_field_meta — 字段扩展元数据（显示名/枚举/敏感标记）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| dataset_id | bigint | 否 | UQ(dataset_id,field_name) | — | 关联 dw_dataset_table.id |
| field_name | varchar(128) | 否 | UQ(dataset_id,field_name) | — | 字段名（对应 dw_dataset_field.name） |
| display_name | varchar(128) | 是 |  | — | 中文含义/显示名 |
| alias | varchar(128) | 是 |  | — | 别名（LLM 可能用到的其他叫法） |
| enum_values | varchar(1000) | 是 |  | — | 枚举值（JSON 数组） |
| is_sensitive | tinyint | 是 |  | 0 | 是否敏感字段：0=否，1=是 |
| is_indexed | tinyint | 是 |  | 0 | 是否索引/推荐过滤 |
| description | varchar(500) | 是 |  | — | 字段说明 |
| semantic_role | varchar(32) | 是 |  | NULL | 语义角色声明：`PERSON_NAME`/`PERSON_ID`/`URI`/`MODULE`/`TIME`/`METRIC`/`DIMENSION`/`ENUM`；NULL=未声明，`dataset-catalog` 返回推断值并标记 `roleSource=INFERRED`（V7 新增） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_dataset_recommend — 数据集 AI 查询推荐（每集一条）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| dataset_id | bigint | 否 | UQ | — | 关联 dw_dataset_table.id |
| recommended_filters | varchar(1000) | 是 |  | — | 推荐过滤字段（JSON 数组） |
| recommended_dimensions | varchar(1000) | 是 |  | — | 推荐维度字段（JSON 数组） |
| recommended_metrics | varchar(1000) | 是 |  | — | 推荐度量字段（JSON 数组） |
| recommended_time_field | varchar(128) | 是 |  | — | 推荐时间字段 |
| sample_queries | text | 是 |  | — | 示例查询（JSON 数组） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_dataset_join — 数据集多表 JOIN 配置

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| dataset_id | bigint | 否 | IDX | — | 主数据集ID（左表） |
| join_dataset_id | bigint | 否 |  | — | 关联数据集ID（右表） |
| join_type | varchar(16) | 否 |  | LEFT | JOIN类型：LEFT/INNER/RIGHT/FULL |
| left_field | varchar(128) | 否 |  | — | 左表关联字段 |
| right_field | varchar(128) | 否 |  | — | 右表关联字段 |
| enabled | tinyint | 否 |  | 1 | 是否启用 |
| sort_order | int | 否 |  | 0 | 排序（多个JOIN时） |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_published_api — 数据集发布 API（token 摘要存储）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(128) | 否 |  | — | 接口名称 |
| dataset_id | bigint | 否 | IDX | — | 源数据集ID |
| api_code | varchar(32) | 否 | UQ | — | 接口编码（开放路径段） |
| token | varchar(255) | 否 |  | (空串) | 历史令牌（明文/ENCv1，B2-C3 起废弃） |
| token_hash | varchar(64) | 是 |  | — | 令牌摘要 SHA-256(salt+明文) |
| token_salt | varchar(64) | 是 |  | — | 令牌盐 |
| description | varchar(1000) | 是 |  | — | 描述 |
| status | tinyint | 否 |  | 1 | 1=启用 0=停用 |
| create_by | varchar(64) | 是 |  | — | 创建人 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| deleted | int | 否 |  | 0 | 删除标记 |

### dw_materialized_table — Doris 物化表刷新配置

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| table_name | varchar(100) | 否 | UQ | — | 物化表名（Doris） |
| description | varchar(500) | 是 |  | — | 说明 |
| refresh_sql | text | 否 |  | — | 刷新 SQL（SELECT 形式，INSERT...SELECT 由执行器包裹） |
| sort_order | int | 是 |  | 0 | 刷新顺序 |
| enabled | tinyint | 是 |  | 1 | 1=启用 0=禁用 |
| refresh_interval | int | 是 |  | 300 | 刷新间隔（秒） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_seatunnel_job — SeaTunnel 作业执行记录

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| job_id | varchar(100) | 否 |  | — | SeaTunnel 分配的作业ID |
| job_name | varchar(200) | 是 |  | — | 作业名（带唯一后缀） |
| job_type | varchar(50) | 是 |  | — | cdc_sync / etl_transform |
| status | varchar(20) | 是 |  | — | CREATED/RUNNING/FAILED/CANCELED |
| start_time | datetime | 是 |  | — | 开始时间 |
| end_time | datetime | 是 |  | — | 结束时间 |
| read_row_count | bigint | 是 |  | 0 | 已读取行数 |
| write_row_count | bigint | 是 |  | 0 | 已写入行数 |
| config | json | 是 |  | — | SeaTunnel Job HOCON 配置 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### dw_sync_restart_batch — CDC 批量重启批次进度（多实例共享）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| batch_id | varchar(36) | 否 | PK | — | 批次ID（UUID） |
| status | varchar(24) | 否 | IDX | — | QUEUED/RUNNING/SUCCEEDED/COMPLETED_WITH_ERRORS/FAILED/INTERRUPTED |
| total | int | 否 |  | 0 | 批次内任务总数 |
| processed | int | 否 |  | 0 | 已处理任务数 |
| started | int | 否 |  | 0 | 成功启动任务数 |
| failed | int | 否 |  | 0 | 失败任务数 |
| active_task_id | bigint | 是 |  | — | 当前处理任务ID（dw_sync_task.id） |
| active_table | varchar(200) | 是 |  | — | 当前处理源表名 |
| errors | text | 是 |  | — | 失败明细（JSON 数组字符串） |
| submitted_at | datetime | 否 |  | — | 提交时间 |
| finished_at | datetime | 是 |  | — | 结束时间 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 进度心跳；自动更新 |

### dw_sync_task — 同步任务（CDC/批量，水位与作业 ID 登记）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键 |
| name | varchar(200) | 否 |  | — | 任务名称 |
| source_datasource_id | bigint | 否 |  | — | 源数据源ID |
| source_table | varchar(200) | 否 |  | — | 源表名 |
| target_table | varchar(200) | 否 |  | — | Doris 目标表（落 *_cdc_data） |
| sync_mode | varchar(20) | 是 |  | cdc | cdc=实时CDC，batch=定时批量 |
| cron_expression | varchar(100) | 是 |  | — | 批量模式 cron 表达式 |
| seatunnel_job_id | varchar(100) | 是 |  | — | SeaTunnel 作业ID |
| status | varchar(20) | 是 |  | stopped | stopped/running/error |
| last_sync_time | datetime | 是 |  | — | 最近同步时间 |
| sync_count | bigint | 是 |  | 0 | 已同步行数 |
| error_message | text | 是 |  | — | 最近错误信息 |
| incremental_column | varchar(100) | 是 |  | — | 增量同步依据列名（update_time/create_time/id） |
| last_watermark | varchar(100) | 是 |  | — | 上次同步水位线（时间戳或最大ID） |
| exclude_columns | varchar(1000) | 是 |  | — | 排除同步列名(逗号分隔) |
| create_by | varchar(50) | 是 |  | — | 创建人用户名 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| deleted | tinyint | 是 |  | 0 | 删除标记 |

### bi_chart_view — 图表视图（轴/样式/过滤/联动/下钻/高级配置）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(128) | 否 |  | — | 图表名称 |
| title | varchar(128) | 是 |  | — | 图表标题 |
| panel_id | bigint | 否 | IDX | — | 所属大屏ID |
| table_id | bigint | 是 | IDX | — | 关联数据集ID（跨库 dw_dataset_table.id） |
| type | varchar(32) | 否 |  | — | 图表类型（bar/line/pie/table-normal/gauge/map 等） |
| render | varchar(16) | 是 |  | echarts | 渲染引擎 |
| x_axis | text | 是 |  | — | X轴字段（JSON） |
| x_axis_ext | text | 是 |  | — | X轴扩展字段 |
| y_axis | text | 是 |  | — | Y轴字段（JSON） |
| y_axis_ext | text | 是 |  | — | Y轴扩展字段 |
| custom_attr | text | 是 |  | — | 视觉属性（JSON） |
| custom_style | text | 是 |  | — | 样式（JSON） |
| custom_filter | text | 是 |  | — | 过滤条件（JSON） |
| result_count | int | 是 |  | 1000 | 最大返回行数 |
| refresh_enable | int | 是 |  | 0 | 是否自动刷新 |
| refresh_time | int | 是 |  | 60 | 刷新间隔（秒） |
| linkage_config | text | 是 |  | — | 联动配置（JSON） |
| jump_config | text | 是 |  | — | 跳转配置（JSON） |
| drill_config | text | 是 |  | — | 下钻配置（JSON） |
| advanced_config | text | 是 |  | — | 高级配置（JSON：辅助线/阈值/趋势线/预测） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### bi_panel_group — 大屏/仪表板定义（草稿主行）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(128) | 否 |  | — | 大屏名称 |
| pid | bigint | 是 |  | 0 | 父级ID |
| level | int | 是 |  | 1 | 层级 |
| node_type | varchar(16) | 是 |  | panel | folder=文件夹，panel=大屏 |
| panel_style | longtext | 是 |  | — | 全局样式（JSON） |
| panel_data | longtext | 是 |  | — | 组件布局（JSON） |
| snapshot | mediumtext | 是 |  | — | 看板预览快照（base64） |
| status | varchar(16) | 是 |  | draft | draft / published |
| publish_scope | varchar(16) | 否 |  | ALL | 发布范围：ALL/SELECTED |
| is_home | tinyint | 否 |  | 0 | 系统首页驾驶舱标记（0=否，1=是，全局唯一） |
| create_by | varchar(64) | 是 |  | — | 创建人 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_by | varchar(64) | 是 |  | — | 更新人 |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |
| deleted | int | 是 |  | 0 | 删除标记 |
| is_default | tinyint | 是 |  | 0 | 默认驾驶舱标记（1=系统内置默认，全表唯一） |

### bi_panel_design — 大屏组件布局

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| panel_id | bigint | 否 | IDX | — | 所属大屏ID |
| component_id | varchar(64) | 否 |  | — | 组件唯一标识 |
| component_type | varchar(16) | 是 |  | view | view=图表，public=公共 |
| component_style | text | 是 |  | — | 组件样式（JSON） |
| component_position | text | 是 |  | — | 组件位置（JSON） |
| component_details | text | 是 |  | — | 组件详情（JSON） |
| update_time | datetime | 是 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### bi_panel_filter — 大屏过滤组件

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| panel_id | bigint | 否 | IDX | — | 所属大屏ID |
| component_id | varchar(64) | 否 |  | — | 组件唯一标识 |
| filter_type | varchar(32) | 否 |  | — | 过滤类型：select/daterange/text/number |
| field_name | varchar(128) | 是 |  | — | 绑定的数据集字段名 |
| dataset_id | bigint | 是 |  | — | 绑定的数据集ID（跨库可空） |
| label | varchar(128) | 是 |  | — | 显示标签 |
| default_value | varchar(256) | 是 |  | — | 默认值 |
| options_json | text | 是 |  | — | 选项配置（JSON） |
| style_json | text | 是 |  | — | 样式配置（JSON） |
| required | tinyint | 否 |  | 0 | 是否必填 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### bi_panel_share — 大屏分享配置（user/role）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| panel_id | bigint | 否 | IDX | — | 大屏ID |
| target_type | varchar(16) | 否 |  | — | user / role |
| target_id | bigint | 否 |  | — | 目标用户/角色ID |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |

### bi_panel_publish_user — 大屏发布用户授权

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| panel_id | bigint | 否 | PK(panel_id,user_id) | — | 大屏ID |
| user_id | bigint | 否 | PK(panel_id,user_id) | — | 获准查看的用户ID |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 授权时间 |

### bi_panel_publish_target — 大屏发布目标（角色/角色组）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 主键（雪花ID） |
| panel_id | bigint | 否 | UQ(panel,type,target) | — | 大屏ID |
| target_type | varchar(20) | 否 | UQ(panel,type,target) | — | ROLE=角色 / ROLE_GROUP=角色组 |
| target_id | bigint | 否 | UQ(panel,type,target) | — | 目标ID（sys_role.id / sys_role_group.id） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |

### bi_panel_published — 大屏发布冻结内容（查看端读此表）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| panel_id | bigint | 否 | PK | — | 大屏ID（bi_panel_group.id） |
| content | longtext | 否 |  | — | 发布冻结内容JSON（panelStyle/panelData/snapshot/charts[]/publishScope） |
| publish_scope | varchar(32) | 是 |  | ALL | 发布范围 ALL/SELECTED/ROLE/ROLE_GROUP |
| published_by | varchar(64) | 是 |  | — | 发布人 |
| published_time | datetime | 是 |  | — | 发布时间 |

### bi_panel_link — 大屏公开链接（token 唯一，含上下文快照）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| panel_id | bigint | 否 | UQ | — | 大屏ID（每屏一条） |
| token | varchar(64) | 否 | UQ | — | 公开链接不透明令牌 |
| context_snapshot | json | 是 |  | — | 创建分享时的用户上下文快照（公开页身份来源） |
| valid | int | 否 |  | 1 | 是否有效 |
| enable_pwd | int | 是 |  | 0 | 是否启用密码 |
| pwd | varchar(128) | 是 |  | — | 访问密码（BCrypt哈希） |
| expire_time | datetime | 是 |  | — | 链接过期时间（到期拒绝公开访问） |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |

### bi_panel_home_scope — 驾驶舱首页作用域绑定

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| scope_type | varchar(16) | 否 | UQ(scope_type,scope_id) | — | 作用域类型：ROLE_GROUP / USER |
| scope_id | bigint | 否 | UQ(scope_type,scope_id) | 0 | 作用域ID |
| panel_id | bigint | 否 |  | — | 首页大屏ID |
| create_by | varchar(64) | 是 |  | — | 创建人 |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |
| update_by | varchar(64) | 是 |  | — | 更新人 |
| update_time | datetime | 否 |  | CURRENT_TIMESTAMP | 更新时间；自动更新 |

### bi_panel_template — 大屏模板（含图表配置 JSON）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| name | varchar(128) | 否 |  | — | 模板名称 |
| template_type | varchar(16) | 是 |  | self | system=系统，self=自建 |
| category | varchar(16) | 是 |  | — | 模板分类：ops/overview/monitor，NULL=未分类 |
| panel_style | longtext | 是 |  | — | 全局样式（JSON） |
| panel_data | longtext | 是 |  | — | 组件布局（JSON） |
| charts | longtext | 是 |  | — | 图表配置（JSON 数组，含原始ID与完整渲染配置） |
| snapshot | mediumtext | 是 |  | — | 缩略图（base64） |
| create_by | varchar(64) | 是 |  | — | 创建人 |
| create_time | datetime | 是 |  | CURRENT_TIMESTAMP | 创建时间 |

### bi_template_usage — 模板使用记录

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| template_id | bigint | 否 | IDX | — | 模板ID |
| panel_id | bigint | 否 | IDX | — | 由模板创建的大屏ID |
| user_id | bigint | 否 |  | — | 使用者用户ID |
| username | varchar(64) | 是 |  | — | 使用者用户名（网关注入） |
| real_name | varchar(64) | 是 |  | — | 使用者姓名（网关注入） |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 使用时间 |

### bi_user_favorite — 用户收藏（panel/dataset）

| 列 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint | 否 | PK | — | 雪花ID |
| user_id | bigint | 否 | UQ(user,type,target) | — | 用户ID |
| target_type | varchar(32) | 否 | UQ(user,type,target) | — | 收藏类型：panel / dataset |
| target_id | bigint | 否 | UQ(user,type,target) | — | 目标ID |
| create_time | datetime | 否 |  | CURRENT_TIMESTAMP | 创建时间 |

## monitor_db 域（微服务拆库，2026-11-28）

### 表清单（7 张）

| 表 | 说明 | 列数 |
|---|---|---|
| monitor_alert_channel | 通知渠道配置表 | 13 |
| monitor_alert_event | 告警事件表 | 19 |
| monitor_log | 监控日志表 | 10 |
| monitor_notification_history | 通知历史记录表 | 20 |
| monitor_rule | 监控规则表 | 30 |
| monitor_system_metric | 系统指标时序表 | 8 |
| sys_scheduler_job_slot | 集群定时任务槽位（Redis 主备切换下的强一致判重） | 7 |

### 列定义

### monitor_alert_channel — 通知渠道配置表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID |
| name | varchar(100) | 否 | - | 渠道名称 |
| type | enum('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') | 否 | - | 渠道类型 |
| config | json | 否 | - | 配置参数 JSON |
| priority | int | 否 | 0 | 优先级（数字越小优先级越高） |
| enabled | tinyint | 否 | 1 | 是否启用 |
| test_status | varchar(20) | 否 | NULL | 测试状态：success/fail/error |
| test_error_message | text | 否 | - | 测试错误信息 |
| last_test_time | datetime | 否 | NULL | 最后测试时间 |
| create_by | varchar(50) | 否 | NULL | 创建人 |
| update_by | varchar(50) | 否 | NULL | 更新人 |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 否 | - | 更新时间 |

### monitor_alert_event — 告警事件表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID（雪花） |
| rule_id | bigint | 否 | - | 监控规则 ID |
| rule_name | varchar(100) | 否 | NULL | 规则名称快照 |
| alert_type | varchar(32) | 否 | 'DATASET' | 告警类型：DATASET=数据集指标，SYSTEM=系统预置 |
| metric_name | varchar(100) | 否 | NULL | 命中指标名称 |
| metric_field | varchar(100) | 否 | NULL | 命中指标字段（数据集字段或系统指标键） |
| operator | varchar(16) | 否 | NULL | 运算符 |
| trigger_value | varchar(64) | 否 | NULL | 触发值 |
| expected_value | varchar(64) | 否 | NULL | 阈值 |
| alert_methods | varchar(200) | 否 | NULL | 告警方式快照 JSON：SITE_POPUP/SITE_GLOBAL/EMAIL |
| alert_position | varchar(32) | 否 | NULL | 站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER |
| alert_level | varchar(16) | 否 | NULL | 告警等级快照：LOW/MEDIUM/HIGH |
| notification_content | text | 否 | - | 告警内容 |
| site_read | tinyint | 否 | 0 | 站内已读：0=未读，1=已读 |
| site_read_time | datetime | 否 | NULL | 站内已读时间 |
| trigger_time | datetime | 否 | - | 触发时间 |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 否 | - | 更新时间 |
| deleted | tinyint | 否 | 0 | 逻辑删除：0=未删除，1=已删除 |

### monitor_log — 监控日志表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID |
| rule_id | bigint | 否 | - | 监控规则 ID |
| rule_name | varchar(100) | 否 | NULL | 规则名称 |
| run_time | datetime | 否 | - | 执行时间 |
| status | enum('SUCCESS','TRIGGERED','NORMAL','ERROR') | 否 | - | 执行状态 |
| collected_value | varchar(200) | 否 | NULL | 采集值/执行结果说明 |
| duration_ms | int | 否 | NULL | 耗时 (毫秒) |
| error_message | text | 否 | - | 错误信息 |
| ai_result | text | 否 | - | AI 分析结果（遗留列） |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |

### monitor_notification_history — 通知历史记录表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID |
| rule_id | bigint | 否 | - | 监控规则 ID |
| rule_name | varchar(100) | 否 | NULL | 规则名称 |
| event_id | bigint | 否 | NULL | 关联告警事件 ID |
| channel_type | enum('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') | 否 | NULL | 通知渠道类型 |
| channel_name | varchar(100) | 否 | NULL | 渠道名称 |
| recipient | varchar(200) | 否 | NULL | 接收者 (手机号/邮箱等) |
| trigger_value | varchar(200) | 否 | NULL | 触发值 |
| expected_value | varchar(200) | 否 | NULL | 预期值/阈值 |
| metric_field | varchar(100) | 否 | NULL | 触发指标字段 |
| operator | varchar(10) | 否 | NULL | 比较运算符 |
| notification_content | text | 否 | - | 通知内容 |
| ai_analysis | text | 否 | - | AI 分析结果 |
| send_status | enum('PENDING','SENT','FAILED','RETRY') | 否 | 'PENDING' | 发送状态 |
| error_message | text | 否 | - | 错误信息 |
| fail_reason | text | 否 | - | 失败原因（遗留列） |
| retry_count | int | 否 | 0 | 重试次数 |
| sent_time | datetime | 否 | NULL | 发送时间 |
| trigger_time | datetime | 否 | NULL | 告警触发时间 |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |

### monitor_rule — 监控规则表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID |
| name | varchar(100) | 否 | - | 规则名称 |
| rule_code | varchar(64) | 否 | NULL | 系统预置规则编码（如 DLQ_DEAD_LETTER），用户自建为 NULL |
| system_preset | tinyint | 否 | 0 | 1=系统预置规则：禁删可改 |
| description | varchar(500) | 否 | NULL | 任务描述/规则描述 |
| datasource_id | bigint | 否 | NULL | 关联的数据集数据源 ID（SYSTEM 预置规则为 NULL） |
| datasource_type | varchar(20) | 否 | NULL | 数据源类型（遗留列） |
| dataset_id | bigint | 否 | NULL | 关联数据集 ID（data-warehouse dw_dataset_table.id） |
| exec_user_id | bigint | 否 | NULL | 规则执行用户 ID（数据集 SQL 系统参数注入身份） |
| dataset_table_name | varchar(100) | 否 | NULL | 数据集名称（展示用，SYSTEM 预置规则为 NULL） |
| metric_fields | json | 否 | NULL | 指标字段配置 [{"field":"count(*)","operator":">","threshold":100,"metricName":"订单总量"}] |
| metric_fields_json | text | 否 | - | 指标字段配置（遗留冗余列） |
| alert_type | varchar(32) | 否 | 'DATASET' | 告警类型：DATASET=自定义数据集指标，SYSTEM=系统预置告警 |
| alert_methods | varchar(200) | 否 | NULL | 告警方式 JSON 数组：SITE_POPUP=站内弹窗，SITE_GLOBAL=全局提示，EMAIL=邮箱 |
| alert_position | varchar(32) | 否 | 'TOP_RIGHT' | 站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER |
| alert_level | varchar(32) | 否 | 'MEDIUM' | 告警等级：LOW=一般，MEDIUM=重要，HIGH=紧急 |
| cron_expression | varchar(50) | 否 | - | Cron 表达式，例如：0 */5 * * * ? |
| enabled | tinyint | 否 | 0 | 是否启用：0=禁用，1=启用 |
| status | varchar(20) | 否 | 0 | 运行状态：0=空闲，1=执行中 |
| last_run_time | datetime | 否 | NULL | 上次执行时间 |
| next_run_time | datetime | 否 | NULL | 下次预计执行时间 |
| error_count | int | 否 | 0 | 错误次数 |
| channel_ids | json | 否 | NULL | 通知渠道 ID 列表 |
| notification_limit | int | 否 | 0 | 通知总次数上限，0 表示不限制 |
| notification_count | int | 否 | 0 | 已通知次数 |
| create_by | varchar(100) | 否 | NULL | 创建人 |
| update_by | varchar(100) | 否 | NULL | 更新人 |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |
| update_time | datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 否 | - | 更新时间 |
| deleted | tinyint | 否 | 0 | 逻辑删除标记：0=未删除，1=已删除 |

### monitor_system_metric — 系统指标时序表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键 ID（雪花） |
| metric_key | varchar(64) | 否 | - | 指标键：CONNECTION_FAIL/CONNECTION_TIMEOUT/CONNECTION_BROKEN/POOL_EXHAUSTED/QUERY_RESPONSE_TIME/CONN_ACQUIRE_WAIT/QUERY_EXEC_TIME/TRANSFER_RATE/AUTH_FAIL/PERMISSION_CHANGE/ABNORMAL_ACCESS/PWD_EXPIRING |
| datasource_id | bigint | 否 | NULL | 关联数据源 ID（全局类指标为空） |
| metric_value | double | 否 | - | 指标值 |
| unit | varchar(16) | 否 | NULL | 单位：ms/MB/s/count |
| context | varchar(500) | 否 | NULL | 上下文 JSON（主机、错误信息等） |
| event_time | datetime | 否 | - | 指标发生时间 |
| create_time | datetime | 否 | CURRENT_TIMESTAMP | 创建时间 |

### sys_scheduler_job_slot — 集群定时任务槽位（Redis 主备切换下的强一致判重）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint NOT NULL AUTO_INCREMENT | 否 | - | 主键 |
| job_name | varchar(128) | 否 | - | 任务标识 |
| slot_key | varchar(64) | 否 | - | 时间桶，如 202610221905 |
| node | varchar(160) | 否 | - | 抢占节点 hostname:pid |
| status | varchar(16) | 否 | 'RUNNING' | RUNNING/DONE |
| acquired_time | datetime(3) | 否 | - | 抢占时间 |
| expire_time | datetime(3) | 否 | - | 失效时间，过期后可重新抢占 |

### 引用关系（逻辑外键，monitor_db）

| 子表.列 | 引用目标 | 关系说明 |
|---|---|---|
| monitor_alert_event.rule_id | monitor_rule.id | 告警事件触发规则 |
| monitor_notification_history.rule_id | monitor_rule.id | 通知历史所属规则 |
| monitor_notification_history.event_id | monitor_alert_event.id | 通知历史关联事件 |
| monitor_log.rule_id | monitor_rule.id | 执行日志所属规则 |

```mermaid
erDiagram
    monitor_rule ||--o{ monitor_alert_event : "rule_id"
    monitor_alert_event ||--o{ monitor_notification_history : "event_id"
    monitor_rule ||--o{ monitor_notification_history : "rule_id"
    monitor_rule ||--o{ monitor_log : "rule_id"
```

## kb_service 域（微服务拆库，2026-11-28）

### 表清单（12 张）

| 表 | 说明 | 列数 |
|---|---|---|
| kb_approval_record | 通用审批记录(只追加) | 15 |
| kb_base | 知识库空间 | 21 |
| kb_base_acl_dept | 知识空间可见组织中间表 | 5 |
| kb_category | 文档分类(树) | 12 |
| kb_chat_message | 知识库多轮对话消息与反馈 | 11 |
| kb_chat_session | 知识库多轮对话会话 | 8 |
| kb_chunk | 文档切片 | 14 |
| kb_document | 文档主表 | 25 |
| kb_document_acl_dept | 文档可见组织中间表 | 5 |
| kb_eval_case | RAG黄金评测用例表 | 9 |
| kb_eval_run | RAG黄金评测运行记录表 | 10 |
| kb_wiki_page | LLM自动生成百科词条 | 18 |
| ont_class | 本体概念类 | 12 |
| ont_property | 本体属性 | 12 |
| ont_relation | 本体关系 | 11 |
| flyway_schema_history_kb | kb_service 库 Flyway 版本历史 | 10 |

### 列定义

### kb_approval_record — 通用审批记录(只追加)

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| biz_type | varchar(16) | 否 | - | DOC/ONTOLOGY |
| biz_id | bigint | 否 | - |  |
| action | varchar(16) | 否 | - | SUBMIT/APPROVE/REJECT |
| from_status | varchar(16) | 否 | - |  |
| to_status | varchar(16) | 否 | - |  |
| operator_id | bigint | 否 | - |  |
| operator_name | varchar(128) | 否 | NULL | 操作人名称 |
| comment | varchar(512) | 否 | NULL |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### kb_base — 知识库空间

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户 |
| name | varchar(128) | 否 | - | 知识库名称 |
| description | varchar(512) | 否 | NULL | 描述 |
| acl_roles | varchar(512) | 否 | NULL | 可访问角色，逗号分隔，空=租户内公开 |
| acl_dept_ids | varchar(1024) | 否 | NULL | 可见组织ID列表(逗号分隔) |
| acl_user_ids | varchar(1024) | 否 | NULL | 可见用户ID列表(逗号分隔) |
| security_level | varchar(16) | 否 | 'NORMAL' | 密级/隔离级别: NORMAL/HIGH/STRICT |
| auto_publish_wiki | tinyint(1) | 否 | 0 | Wiki 自动发布开关(1=直接发布 0=待审批) |
| rag_chunk_size | int | 否 | 300 | 默认切块大小(字符) |
| rag_chunk_overlap | int | 否 | 40 | 切块重叠长度 |
| rag_top_k | int | 否 | 5 | 检索返回 TopK |
| rag_vector_weight | decimal(4,2) | 否 | 0.60 | 向量召回权重 |
| rag_bm25_weight | decimal(4,2) | 否 | 0.40 | BM25 召回权重 |
| rag_rerank_enabled | tinyint(1) | 否 | 1 | 是否开启 Rerank 精排 |
| rag_rerank_threshold | decimal(4,2) | 否 | 0.35 | Rerank 最小阈值 |
| rag_model_logic_code | varchar(64) | 是 | chat-fast | 关联 AI 网关逻辑模型别名 |
| deleted | bigint | 否 | 0 | 0=正常，否则=行id |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### kb_category — 文档分类(树)

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| kb_id | bigint | 否 | - | 所属知识库 |
| parent_id | bigint | 否 | 0 | 父分类，0=根 |
| ancestors | varchar(512) | 否 | 0 | 祖级路径，如 0,12,35（不含自身） |
| name | varchar(128) | 否 | - |  |
| sort_order | int | 否 | 0 |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### kb_chat_message — 知识库多轮对话消息与反馈

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| session_id | bigint | 否 | - |  |
| role | varchar(16) | 否 | - | USER / ASSISTANT |
| content | mediumtext | 否 | - |  |
| citations_json | mediumtext | 否 | - |  |
| trace_id | varchar(64) | 否 | NULL |  |
| feedback | varchar(16) | 否 | 'NONE' | NONE / LIKE / DISLIKE |
| feedback_note | varchar(500) | 否 | NULL |  |
| converted_wiki_id | bigint | 否 | NULL |  |
| created_at | datetime | 否 | CURRENT_TIMESTAMP |  |

### kb_chat_session — 知识库多轮对话会话

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| kb_id | bigint | 否 | NULL |  |
| user_id | bigint | 否 | - |  |
| title | varchar(200) | 否 | '新对话' |  |
| deleted | bigint | 否 | 0 |  |
| created_at | datetime | 否 | CURRENT_TIMESTAMP |  |
| updated_at | datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 否 | - |  |

### kb_chunk — 文档切片

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 即 chunk_id，全局唯一(雪花) |
| tenant_id | bigint | 否 | - |  |
| doc_id | bigint | 否 | - |  |
| content | mediumtext | 否 | - |  |
| window_content | mediumtext | 否 | - | 前后比例上下文窗口文本 |
| window_start | int | 否 | NULL | window_content 在原文中的起始字符偏移 |
| window_end | int | 否 | NULL | window_content 在原文中的结束字符偏移 |
| page_no | int | 否 | NULL |  |
| section_path | varchar(512) | 是 | NULL | 结构化章节路径 (V19) |
| tags | varchar(512) | 是 | NULL | 标签快照 |
| biz_entity | varchar(128) | 是 | NULL | 业务实体/岗位标识快照 |
| topic_key | varchar(128) | 是 | NULL | 同族多变体共性主题键 (V19) |
| scope_key | varchar(128) | 是 | NULL | 同族多变体限定维度键 (V19) |
| doc_version | int | 否 | 1 | 所属文档版本号 |
| doc_status | varchar(16) | 否 | 'ACTIVE' | 切片检索状态: ACTIVE/DEPRECATED |
| org_scope | varchar(512) | 是 | NULL | 组织可见范围快照 |
| visible_roles | varchar(512) | 是 | NULL | 可见角色快照 |
| authority_score | decimal(4,2) | 否 | 1.00 | 权威度权重 |
| embedding_model_version | varchar(64) | 否 | 'v1' | Embedding模型版本 |
| sync_status | varchar(16) | 否 | 'NONE' |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### kb_document — 文档主表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| kb_id | bigint | 否 | - |  |
| category_id | bigint | 否 | NULL |  |
| dept_id | bigint | 否 | NULL | 所属组织(部门)ID |
| share_type | varchar(32) | 否 | 'SELF_DEPT' | 分享类型: SELF_DEPT(仅本单位)/SELECTED_DEPTS(选择单位) |
| acl_mode | varchar(32) | 否 | 'SPACE_INHERIT' | 权限模式: SPACE_INHERIT/CUSTOM (V19) |
| acl_dept_ids | varchar(1024) | 是 | NULL | 可见组织ID兼容列(已迁移至 kb_document_acl_dept) |
| title | varchar(256) | 否 | - |  |
| tags | varchar(512) | 是 | NULL | 文档标签(逗号分隔) |
| biz_entity | varchar(128) | 是 | NULL | 业务实体/岗位标识(用于前置硬过滤与版本替换) |
| topic_key | varchar(128) | 是 | NULL | 同族多变体共性主题键 (V19) |
| scope_key | varchar(128) | 是 | NULL | 同族多变体限定维度键 (V19) |
| file_url | varchar(1024) | 否 | NULL |  |
| file_type | varchar(32) | 否 | NULL |  |
| file_hash | varchar(64) | 否 | NULL | 文件 SHA-256 哈希 |
| simhash | bigint | 是 | NULL | 正文64位SimHash指纹(用于近似去重) |
| content_text | mediumtext | 是 | NULL | 手工输入文档正文内容 |
| approval_status | varchar(16) | 否 | 'DRAFT' | DRAFT/PENDING/APPROVED/REJECTED |
| sync_status | varchar(16) | 否 | 'NONE' | NONE/PENDING/SYNCED/FAILED，Phase 0 未使用 |
| retry_count | int | 否 | 0 | 四库同步失败补偿重试次数 |
| error_msg | varchar(1000) | 否 | NULL | 同步异常信息 |
| doc_version | int | 否 | 1 | 文档版本号(从1递增) |
| effective_date | datetime(3) | 是 | NULL | 生效日期 |
| superseded_by | bigint | 是 | NULL | 替代本版本的新版文档ID |
| effective_until | datetime(3) | 是 | NULL | 可选有效期截止时间 |
| lifecycle_status | varchar(16) | 否 | 'ACTIVE' | 生命周期状态: ACTIVE/ARCHIVED/EXPIRED |
| doc_status | varchar(16) | 否 | 'ACTIVE' | 文档检索状态: ACTIVE/DEPRECATED |
| org_scope | varchar(512) | 是 | NULL | 组织可见范围快照 |
| visible_roles | varchar(512) | 是 | NULL | 可见角色快照 |
| authority_score | decimal(4,2) | 否 | 1.00 | 权威度权重(0.00~10.00) |
| embedding_model_version | varchar(64) | 否 | 'v1' | Embedding模型版本 |
| content_density | varchar(16) | 否 | 'NORMAL' | 信息密度级别: HIGH/NORMAL/LOW |
| summary_zh | text | 是 | NULL | 外文核心文档中文摘要索引 |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### kb_base_acl_dept — 知识空间可见组织中间表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 否 | - | 知识空间ID |
| dept_id | bigint | 否 | - | 授权可见部门ID |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |

### kb_document_acl_dept — 文档可见组织中间表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| doc_id | bigint | 否 | - | 文档ID |
| dept_id | bigint | 否 | - | 授权可见部门ID |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |

### kb_knowledge_gap — RAG知识缺口记录表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 是 | NULL | 知识空间ID |
| query_text | varchar(1024) | 否 | - | 用户原始问句 |
| query_hash | char(64) | 否 | '' | 标准化问句 SHA-256 (V19, 唯一索引 uk_kb_gap_tenant_kb_hash) |
| rewritten_query | varchar(1024) | 是 | NULL | 改写后问句 |
| top_score | decimal(6,4) | 否 | 0.0000 | 最高Rerank分数 |
| threshold | decimal(6,4) | 否 | 0.3500 | 拒答阈值 |
| hit_count | int | 否 | 1 | 累计提问次数 |
| last_hit_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 最近一次命中时间 (V19) |
| resolved | tinyint(1) | 否 | 0 | 是否已解决: 0=未解决 1=已解决 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |

### kb_synonym — 企业同义词与黑话映射表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 是 | NULL | 可选绑定空间ID(NULL=租户全局) |
| term | varchar(128) | 否 | - | 标准词/黑话词条 |
| synonyms | varchar(1024) | 否 | - | 同义词/简称列表(逗号分隔) |
| deleted | bigint | 否 | 0 |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |

### kb_wiki_page — LLM自动生成百科词条

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 否 | - | 所属知识库ID |
| category_id | bigint | 否 | NULL | 所属分类ID(用于前置过滤) |
| title | varchar(256) | 否 | - | 词条标准标题 |
| aliases | text | 否 | - | 别名列表(JSON数组) |
| summary | mediumtext | 否 | - | 结构化Markdown百科正文 |
| source_doc_ids | text | 否 | - | 关联源文档ID列表(JSON数组) |
| entity_ids | text | 否 | - | 关联核心实体ID/名称列表(JSON数组) |
| topic_key | varchar(128) | 是 | NULL | 同族多变体共性主题键 (V19) |
| scope_key | varchar(128) | 是 | NULL | 同族多变体限定维度键 (V19) |
| approval_status | varchar(16) | 否 | 'PENDING' | PENDING/APPROVED/REJECTED |
| version | int | 否 | 1 | 乐观锁版本号 |
| last_change_log | text | 否 | - | 大模型本次增量更新摘要与冲突说明 |
| need_review | tinyint(1) | 否 | 0 | 关联源文档删除/回退时置为1 |
| created_by | bigint | 否 | 0 |  |
| updated_by | bigint | 否 | 0 |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |
| deleted | bigint | 否 | 0 | 0=正常，软删置为行id |

### ont_class — 本体概念类

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| parent_id | bigint | 否 | 0 |  |
| code | varchar(64) | 否 | - |  |
| name | varchar(128) | 否 | - |  |
| version | int | 否 | 1 |  |
| approval_status | varchar(16) | 否 | 'DRAFT' |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### ont_property — 本体属性

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| class_id | bigint | 否 | - |  |
| code | varchar(64) | 否 | - |  |
| name | varchar(128) | 否 | - |  |
| data_type | varchar(32) | 否 | - | STRING/INT/DECIMAL/BOOLEAN/DATE/DATETIME/ENUM |
| is_required | tinyint | 否 | 0 |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### ont_relation — 本体关系

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - |  |
| tenant_id | bigint | 否 | - |  |
| source_class_id | bigint | 否 | - |  |
| target_class_id | bigint | 否 | - |  |
| code | varchar(64) | 否 | - |  |
| name | varchar(128) | 否 | - |  |
| deleted | bigint | 否 | 0 |  |
| created_by | bigint | 否 | NULL |  |
| updated_by | bigint | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### 引用关系（逻辑外键，kb_service）

| 子表.列 | 引用目标 | 关系说明 |
|---|---|---|
| kb_category.kb_id | kb_base.id | 分类归属知识库 |
| kb_category.parent_id | kb_category.id | 分类树自关联，0=根 |
| kb_document.kb_id | kb_base.id | 文档归属知识库 |
| kb_document.category_id | kb_category.id | 文档归属分类 |
| kb_base_acl_dept.kb_id | kb_base.id | 知识空间授权可见组织关联 |
| kb_document_acl_dept.doc_id | kb_document.id | 文档授权可见组织关联 |
| kb_chunk.doc_id | kb_document.id | 切片归属文档 |
| kb_wiki_page.kb_id | kb_base.id | 词条归属知识库 |
| kb_wiki_page.category_id | kb_category.id | 词条归属分类 |
| kb_chat_session.kb_id | kb_base.id | 会话归属知识库 |
| kb_chat_message.session_id | kb_chat_session.id | 消息归属会话 |
| ont_class.parent_id | ont_class.id | 本体类树自关联，0=根 |
| ont_property.class_id | ont_class.id | 属性归属本体类 |
| ont_relation.source_class_id | ont_class.id | 本体关系源类 |
| ont_relation.target_class_id | ont_class.id | 本体关系目标类 |

> kb_approval_record.biz_id 为多态引用（biz_type=DOC 时指向 kb_document.id），不画入 ER 图，按 SPEC-DATA-DICTIONARY-06 多态口径管理。

```mermaid
erDiagram
    kb_base ||--o{ kb_category : "kb_id"
    kb_category ||--o{ kb_category : "parent_id"
    kb_base ||--o{ kb_document : "kb_id"
    kb_base ||--o{ kb_base_acl_dept : "kb_id"
    kb_category ||--o{ kb_document : "category_id"
    kb_document ||--o{ kb_document_acl_dept : "doc_id"
    kb_document ||--o{ kb_chunk : "doc_id"
    kb_base ||--o{ kb_wiki_page : "kb_id"
    kb_category ||--o{ kb_wiki_page : "category_id"
    kb_base ||--o{ kb_chat_session : "kb_id"
    kb_chat_session ||--o{ kb_chat_message : "session_id"
    ont_class ||--o{ ont_class : "parent_id"
    ont_class ||--o{ ont_property : "class_id"
    ont_class ||--o{ ont_relation : "source_class_id"
    ont_class ||--o{ ont_relation : "target_class_id"
```

## ai_gateway 域（微服务拆库，2026-11-28）

### 表清单（4 张）

| 表 | 说明 | 列数 |
|---|---|---|
| ai_model_config | 动态AI模型配置 | 13 |
| ai_tenant_quota | AI网关租户QPS与日Token配额 | 7 |
| ai_usage_log | AI调用审计日志 | 13 |
| ai_call_audit | AI调用审计与成本统计(无明文正文) | 15 |
| flyway_schema_history_ai_gw | ai_gateway 库 Flyway 版本历史 | 10 |

### 列定义

### ai_model_config — 动态AI模型配置

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| logic_code | varchar(64) | 否 | - | 逻辑模型编码(chat-default/embed-default/extract-json) |
| model_type | varchar(16) | 否 | - | CHAT/EMBEDDING/RERANK |
| provider | varchar(32) | 否 | - | OPENAI_COMPATIBLE/OLLAMA |
| base_url | varchar(512) | 否 | - | OpenAI 兼容基础地址 |
| api_key_encrypted | text | 否 | - | AES-256-GCM 密文(IV+Cipher Base64) |
| actual_model_name | varchar(128) | 否 | - | 实际模型名(deepseek-chat/text-embedding-v3) |
| timeout_ms | int | 否 | 30000 | 超时毫秒 |
| is_enabled | tinyint | 否 | 1 | 1=启用 0=停用 |
| is_deleted | bigint | 否 | 0 | 0=正常，软删置为行id |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### ai_tenant_quota — AI网关租户QPS与日Token配额

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - |  |
| qps_limit | int | 否 | 20 | 每秒请求上限 |
| daily_token_limit | bigint | 否 | 1000000 | 每日Token上限 |
| is_enabled | tinyint | 否 | 1 | 1=启用 0=停用 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - |  |

### ai_usage_log — AI调用审计日志

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - |  |
| trace_id | varchar(64) | 否 | NULL | 调用链路TraceId |
| caller_service | varchar(64) | 否 | - | 调用方服务 |
| biz_scene | varchar(64) | 否 | - | 业务场景 |
| logic_code | varchar(64) | 否 | - |  |
| actual_model_name | varchar(128) | 否 | NULL |  |
| input_tokens | int | 否 | 0 |  |
| output_tokens | int | 否 | 0 |  |
| latency_ms | bigint | 否 | 0 |  |
| status | varchar(16) | 否 | - | SUCCESS/FAILED |
| error_msg | varchar(512) | 否 | NULL |  |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |

### ai_call_audit — AI调用审计与成本统计(无明文正文)

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| trace_id | varchar(64) | 是 | NULL | 调用链路 TraceId |
| tenant_id | bigint | 否 | - | 租户ID |
| user_id | bigint | 是 | NULL | 调用用户ID |
| model_alias | varchar(64) | 否 | - | 逻辑模型别名 |
| call_type | varchar(16) | 否 | 'CHAT' | 调用类型: CHAT/EMBEDDING/RERANK |
| prompt_tokens | int | 否 | 0 | 输入 Token 数 |
| completion_tokens | int | 否 | 0 | 输出 Token 数 |
| total_tokens | int | 否 | 0 | 总 Token 数 |
| estimated_cost | decimal(12,6) | 否 | 0.000000 | 估算费用(元) |
| latency_ms | bigint | 否 | 0 | 调用耗时(毫秒) |
| status | varchar(16) | 否 | 'SUCCESS' | 状态: SUCCESS/ERROR/BLOCKED |
| guardrail_action | varchar(16) | 否 | 'NONE' | 护栏动作: NONE/MASK/PLACEHOLDER/BLOCK |
| error_code | varchar(64) | 是 | NULL | 脱敏错误码 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 调用时间 |

### kb_eval_case — RAG黄金评测用例表（kb_service）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 否 | - | 知识库空间ID |
| scenario_code | varchar(64) | 是 | NULL | 25类回归场景编码 |
| source_trace_id | varchar(64) | 是 | NULL | 来源Trace ID(点踩沉淀) |
| question | varchar(1024) | 否 | - | 评测问题 |
| expected_doc_ids | text | 是 | NULL | 期望命中文档ID列表(JSON数组) |
| expected_keywords | text | 是 | NULL | 期望命中关键词列表(JSON数组) |
| enabled | tinyint(1) | 否 | 1 | 是否启用: 1=启用 0=停用 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |
| updated_at | datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 否 | - | 更新时间 |

### kb_rag_trace — RAG全链路可观测Trace表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| trace_id | varchar(64) | 否 | - | 全链路Trace ID |
| session_id | bigint | 是 | NULL | 会话ID |
| kb_id | bigint | 是 | NULL | 知识空间ID |
| user_id | bigint | 是 | NULL | 用户ID |
| raw_query | varchar(1024) | 否 | - | 原始问句 |
| rewritten_query | varchar(1024) | 是 | NULL | 改写后问句 |
| pre_filter_json | text | 是 | NULL | 前置硬过滤条件 |
| recall_detail_json | mediumtext | 是 | NULL | 多路召回Top-K及分数 |
| rerank_detail_json | mediumtext | 是 | NULL | Rerank后列表与阈值判定 |
| prompt_summary | text | 是 | NULL | 最终Prompt摘要 |
| route_target | varchar(32) | 否 | 'KB' | 路由目标 |
| path_mode | varchar(32) | 否 | 'AGENTIC_PARALLEL' | 快慢路径模式 |
| latency_ms | bigint | 否 | 0 | 检索耗时(毫秒) |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) |  |

### kb_eval_run — RAG黄金评测运行记录表（kb_service）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| kb_id | bigint | 否 | - | 知识库空间ID |
| config_snapshot_json | text | 是 | NULL | 当次评测空间RAG参数快照(JSON) |
| total_cases | int | 否 | 0 | 总用例数 |
| hit_rate_at_5 | decimal(6,4) | 否 | 0.0000 | Hit Rate@5 (0~1) |
| keyword_hit_rate | decimal(6,4) | 否 | 0.0000 | 关键词命中率 (0~1) |
| avg_latency_ms | bigint | 否 | 0 | 平均检索耗时(毫秒) |
| detail_json | mediumtext | 是 | NULL | 逐条评测详情(JSON) |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 执行时间 |

### 引用关系（逻辑外键，ai_gateway）

| 子表.列 | 引用目标 | 关系说明 |
|---|---|---|
| ai_model_config.tenant_id | ai_tenant_quota.tenant_id | 模型配置归属租户（配额表 tenant_id 唯一） |
| ai_usage_log.tenant_id | ai_tenant_quota.tenant_id | 调用审计归属租户 |

```mermaid
erDiagram
    ai_tenant_quota ||--o{ ai_model_config : "tenant_id"
    ai_tenant_quota ||--o{ ai_usage_log : "tenant_id"
```


---

## 模块：`ai_agent`（多 Agent + Skill 编排服务，Flyway 历史表：`flyway_schema_history_ai_agent_service`）

### ai_agent — 业务级智能体定义（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| code | varchar(64) | 否 | - | 智能体唯一编码 |
| name | varchar(64) | 否 | - | 智能体名称 |
| role_type | varchar(24) | 否 | SPECIALIST | 角色类型: SUPERVISOR/SPECIALIST |
| description | varchar(512) | 否 | - | 能力描述(供Supervisor路由识别) |
| system_prompt | text | 否 | - | 系统人设与执行约束Prompt |
| model_alias | varchar(64) | 否 | chat-default | 逻辑模型别名(走ai-gateway-service) |
| kb_ids_json | varchar(1024) | 是 | [] | 关联知识空间ID列表(JSON数组) |
| max_steps | int | 否 | 12 | 最大执行步数(1~20) |
| enabled | tinyint(1) | 否 | 1 | 是否启用: 1=启用 0=停用 |
| deleted | bigint | 否 | 0 | 逻辑删除: 0=正常, 删除时置为行ID |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 更新时间 |

### ai_skill — 业务技能定义（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| code | varchar(64) | 否 | - | 技能唯一编码 |
| name | varchar(64) | 否 | - | 技能名称 |
| description | varchar(512) | 否 | - | 核心触发描述(首轮注入轻目录) |
| instructions_md | mediumtext | 否 | - | 声明式SOP正文(Markdown) |
| version | int | 否 | 1 | 版本号 |
| status | varchar(16) | 否 | DRAFT | 状态: DRAFT/PUBLISHED |
| visibility | varchar(16) | 否 | TENANT | 可见范围: TENANT/PUBLIC |
| deleted | bigint | 否 | 0 | 逻辑删除: 0=正常, 删除时置为行ID |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 更新时间 |

### ai_tool_registry — 平台工具注册表（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| code | varchar(64) | 否 | - | 工具唯一编码 |
| name | varchar(64) | 否 | - | 工具名称 |
| description | varchar(512) | 否 | - | 工具功能说明 |
| target_service | varchar(64) | 否 | - | 目标微服务标识(kb-service/monitor-service) |
| http_method | varchar(16) | 否 | POST | HTTP请求方法 |
| endpoint_path | varchar(256) | 否 | - | 目标服务相对路径 |
| input_schema_json | text | 否 | - | 入参JSON Schema定义 |
| request_body_template | text | 是 | NULL | 请求体模板(JSON)。支持 `{{name}}` / `{{params}}` / `{{rest}}` 占位符；为空时把路径参数之外的入参原样作为请求体 |
| risk_level | varchar(16) | 否 | READ | 风险等级: READ(自动)/WRITE(需人工确认) |
| required_perm | varchar(64) | 是 | NULL | 所需用户权限编码(用于权限交集校验) |
| ontology_class_code | varchar(64) | 是 | NULL | 预留关联本体类编码 |
| enabled | tinyint(1) | 否 | 1 | 是否启用: 1=启用 0=停用 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 更新时间 |

### ai_agent_skill_rel / ai_skill_tool_rel / ai_agent_tool_rel — 能力绑定关联表（ai_agent）

- `ai_agent_skill_rel`: `id`, `tenant_id`, `agent_id`, `skill_id`, `created_at`
- `ai_skill_tool_rel`: `id`, `tenant_id`, `skill_id`, `tool_code`, `created_at`
- `ai_agent_tool_rel`: `id`, `tenant_id`, `agent_id`, `tool_code`, `created_at`

### ai_agent_run — 智能体运行会话记录（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| user_id | bigint | 否 | - | 发起用户ID |
| trace_id | varchar(64) | 否 | - | 链路TraceId |
| agent_id | bigint | 否 | - | 入口智能体ID |
| agent_code | varchar(64) | 否 | - | 入口智能体编码 |
| agent_name | varchar(64) | 否 | - | 入口智能体名称 |
| user_message | text | 否 | - | 用户原始问题 |
| final_answer | mediumtext | 是 | NULL | 最终回复内容 |
| status | varchar(24) | 否 | RUNNING | RUNNING/WAITING_APPROVAL/COMPLETED/ABORTED/FAILED |
| step_count | int | 否 | 0 | 已执行步数 |
| total_tokens | int | 否 | 0 | 累计消耗Token数 |
| latency_ms | bigint | 否 | 0 | 总耗时(毫秒) |
| messages_json | mediumtext | 是 | NULL | 断点恢复用对话消息快照(JSON) |
| error_message | varchar(512) | 是 | NULL | 异常或熔断原因 |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |
| updated_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 更新时间 |

### ai_agent_step — 智能体执行步骤轨迹（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| run_id | bigint | 否 | - | 运行ID |
| step_no | int | 否 | - | 步骤序号(从1开始) |
| agent_code | varchar(64) | 否 | - | 当前执行Agent编码 |
| step_type | varchar(24) | 否 | - | THINKING/SKILL_LOAD/TOOL_CALL/DELEGATE/FINAL |
| skill_code | varchar(64) | 是 | NULL | 加载的Skill编码 |
| tool_code | varchar(64) | 是 | NULL | 调用的Tool编码 |
| tool_args_json | text | 是 | NULL | 工具入参摘要(JSON) |
| tool_result_summary | mediumtext | 是 | NULL | 工具出参摘要 |
| approval_status | varchar(16) | 否 | NONE | NONE/PENDING/APPROVED/REJECTED |
| approval_comment | varchar(256) | 是 | NULL | 人工审批意见 |
| tokens_used | int | 否 | 0 | 本步消耗Token |
| latency_ms | bigint | 否 | 0 | 本步耗时(毫秒) |
| created_at | datetime(3) | 否 | CURRENT_TIMESTAMP(3) | 创建时间 |

```mermaid
erDiagram
    ai_agent ||--o{ ai_agent_skill_rel : "agent_id"
    ai_skill ||--o{ ai_agent_skill_rel : "skill_id"
    ai_skill ||--o{ ai_skill_tool_rel : "skill_id"
    ai_tool_registry ||--o{ ai_skill_tool_rel : "tool_code"
    ai_agent ||--o{ ai_agent_tool_rel : "agent_id"
    ai_tool_registry ||--o{ ai_agent_tool_rel : "tool_code"
    ai_agent ||--o{ ai_agent_run : "agent_id"
    ai_agent_run ||--o{ ai_agent_step : "run_id"
```


### Phase 2.5 增量表与扩列（V2__agent_runtime_hardening.sql）

- `ai_agent` 扩列：`router_model_alias`（默认 `intent-fast`）、`token_budget`（默认 `32000`）
- `ai_agent_run` 扩列：`checkpoint_json`、`last_step_no`
- `ai_agent_step` 扩列：`args_hash`、`idempotency_key`（唯一键）、`started_at`、`finished_at`、`guardrail_action`
- `ai_tool_registry` 扩列：`source_type`（`REST`/`MCP`）、`mcp_server_id`

#### ai_mcp_server — 租户标准 MCP Server 配置（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| code | varchar(64) | 否 | - | MCP Server 唯一编码 |
| name | varchar(64) | 否 | - | MCP Server 名称 |
| endpoint_url | varchar(512) | 否 | - | MCP 服务端点URL |
| transport | varchar(24) | 否 | STREAMABLE_HTTP | SSE / STREAMABLE_HTTP |
| auth_config_enc | text | 是 | NULL | AES-GCM加密的鉴权Header配置 |
| enabled | tinyint(1) | 否 | 1 | 是否启用 |
| last_synced_at | datetime(3) | 是 | NULL | 最近一次同步tools/list时间 |

#### ai_route_eval_case & ai_route_eval_run — 路由回归评测表（ai_agent）

- `ai_route_eval_case`: `id`, `tenant_id`, `question`, `expected_agent_code`, `expected_skill_code`, `expected_tool_code`, `enabled`, `created_at`, `updated_at`
- `ai_route_eval_run`: `id`, `tenant_id`, `total_cases`, `agent_accuracy`, `skill_accuracy`, `avg_latency_ms`, `detail_json`, `created_at`

#### ai_content_version — 内容型配置版本表（ai_agent，Flyway V30__20261206_content_versioning.sql）

一张通用表承载提示词 / 技能 SOP / 工具说明 / 话术模板 / 消息五类内容，新增类型不需要改表结构。

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | 1 | 租户ID |
| content_type | varchar(32) | 否 | - | `AGENT_PROMPT`/`SKILL_INSTRUCTION`/`TOOL_DESCRIPTION`/`ANSWER_TEMPLATE`/`MESSAGE` |
| content_code | varchar(128) | 否 | - | Agent/Skill/工具编码、模板键或消息键 |
| version | int | 否 | - | 同一编码从 1 递增 |
| body | mediumtext | 否 | - | 内容正文 |
| checksum | char(64) | 否 | - | 正文 SHA-256，用于变更比对与防篡改 |
| status | varchar(16) | 否 | DRAFT | `DRAFT`/`PUBLISHED`/`ARCHIVED` |
| change_note | varchar(500) | 是 | NULL | 变更说明 |
| created_by | varchar(64) | 否 | - | 创建人 |
| published_by | varchar(64) | 是 | NULL | 发布人 |
| published_at | datetime | 是 | NULL | 发布时间 |
| archived_at | datetime | 是 | NULL | 归档时间 |
| rolled_back_from | int | 是 | NULL | 回滚来源版本 |
| deleted | tinyint | 否 | 0 | 逻辑删除 |
| published_guard | varchar(200) | 是 | 生成列 | `status='PUBLISHED' AND deleted=0` 时取 `content_type:content_code`，配合唯一索引保证同编码最多一个生效版本 |

唯一键：`uk_content_version(tenant_id, content_type, content_code, version)`、`uk_content_published(tenant_id, published_guard)`。

#### ai_content_change_log — 内容型配置变更审计流水（ai_agent）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | 1 | 租户ID |
| content_type | varchar(32) | 否 | - | 内容类型 |
| content_code | varchar(128) | 否 | - | 内容编码 |
| action | varchar(24) | 否 | - | `SAVE_DRAFT`/`PUBLISH`/`ROLLBACK`/`ARCHIVE`/`IMPORT` |
| from_version | int | 是 | NULL | 变更前生效版本 |
| to_version | int | 是 | NULL | 变更后目标版本 |
| operator | varchar(64) | 否 | - | 操作人 |
| reason | varchar(500) | 是 | NULL | 变更原因 |
| created_at | datetime | 否 | CURRENT_TIMESTAMP | 操作时间 |

读取侧契约：`ContentVersionService` 按 `(tenant_id, content_type, content_code)` 取唯一 `PUBLISHED` 正文并做 TTL 缓存；发布/回滚/归档后主动失效缓存，归档生效版本后回退到 `application.yaml` 兜底配置。

接口权限：管理接口 `/api/agent/contents/**` 需在 `sys_permission` 登记 `api_path`（权限码 `agent:content:manage`，种子见 `ops/mysql/init/13-ai-agent-menu-seed.sql` 第 8 节，存量库迁移见 `ops/mysql/migration/20261206-agent-content-permission.sql`）。


---

## 模块：`ontology_hub`（独立本体中枢服务 `api/ontology-service`，Flyway 历史表：`flyway_schema_history_ontology_service`）

### 存量本体表增量扩列（平滑接管）

- `ont_class` 增量：`aliases_json`（同义词）、`is_platform_base`（公共基线标识）
- `ont_property` 增量：`aliases_json`、`property_kind`（`ATTRIBUTE`/`METRIC`）、`metric_formula`（指标口径）
- `ont_relation` 增量：`aliases_json`

### ont_data_binding — 本体数据绑定表

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| id | bigint | 否 | - | 主键(雪花) |
| tenant_id | bigint | 否 | - | 租户ID |
| class_id | bigint | 否 | - | 关联本体概念类ID |
| source_service | varchar(64) | 否 | - | 来源微服务 |
| dataset_or_table | varchar(128) | 否 | - | 数据集或物理表标识 |
| primary_key_field | varchar(64) | 否 | - | 主键字段名 |
| display_field | varchar(64) | 否 | - | 展示名称字段名 |
| field_mapping_json | text | 是 | NULL | 本体属性与物理字段映射(JSON) |
| row_scope_field | varchar(64) | 是 | NULL | 行级权限隔离字段 |
| mask_rule_codes_json | varchar(512) | 是 | [] | 关联脱敏规则编码列表(JSON) |
| drift_status | varchar(16) | 否 | SYNCED | SYNCED/DRIFTED/BROKEN |
| enabled | tinyint(1) | 否 | 1 | 是否启用 |

### ont_knowledge_binding — 本体知识绑定表

- `id`, `tenant_id`, `class_id`, `target_type` (`KB_SPACE`/`KB_DOCUMENT`/`KB_WIKI`), `target_id`, `binding_weight`, `drift_status`, `enabled`, `created_at`, `updated_at`

### ont_action — 本体行动绑定表

- `id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type` (`TOOL`/`SKILL`), `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `risk_level` (`LOW`/`MEDIUM`/`HIGH`), `requires_confirmation` (`0`/`1`), `confusable_with` (JSON 数组，易混 `action_code`), `required_slots` (JSON 数组，必填槽位), `drift_status`, `enabled`, `created_at`, `updated_at`

### ont_version_snapshot — 本体版本快照表

- `id`, `tenant_id`, `version_tag`, `snapshot_json`, `published_by`, `created_at`


---

## 日志域统一与数仓等保审计派生（2026-12-03）

### sys_user_log.user_operation_log 增量列（Flyway V2__20261203_unify_operation_audit_log.sql）

| 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| is_audit | tinyint(1) | 否 | 0 | 是否属于等保审计事件（0=否, 1=是） |
| risk_level | varchar(16) | 否 | LOW | 风险等级（LOW / MEDIUM / HIGH） |
| resource_type | varchar(64) | 是 | NULL | 操作对象类型（如 SYS_USER / SYS_ROLE / SYS_CONFIG） |
| resource_id | varchar(64) | 是 | NULL | 操作对象主键或业务标识 |
| before_value | text | 是 | NULL | 变更前关键快照（已脱敏） |
| after_value | text | 是 | NULL | 变更后关键快照（已脱敏） |
| trace_id | varchar(64) | 是 | NULL | 全链路追踪 ID |

### 等保审计派生表（Doris DWD：`datahub.dwd_admin_audit_log`）

- 等保审计由 `user_operation_log` 源头单写，经 SeaTunnel CDC (`ops/seatunnel/jobs/cdc_user_operation_log.conf`) → Doris ODS (`datahub.cdc_user_operation_log`) → Doris DWD (`datahub.dwd_admin_audit_log`，`DUPLICATE KEY`，按 `event_time` 按天动态分区留存 185 天，只读隔离) 清洗派生。
- 原 MySQL 独立审计表已于 2026-12-03 全链路下线清理（`ops/mysql/init/03-log-schema.sql` 现为 5 张活跃表）。

## 数仓元数据域 ADS 与 Ontology 建模（2026-12-04，ADV-181）

- 参照 `admin` 域 `ADS -> 数据集 -> Ontology` 三层链路：
  - **Doris DDL**：`ops/doris/ads_ont_dw_meta.sql`（`datahub` 库新增 5 张 ADS 表：`ads_ont_dw_datasource`、`ads_ont_dw_dataset`、`ads_ont_dw_sync_task`、`ads_ont_dw_materialized_table`、`ads_ont_dw_published_api`）。
  - **data-warehouse Flyway**：`V4__20261204_dw_meta_ads_datasets.sql` 注册 `dw-mysql` 数据源、6 个 `cdc_dw_*` CDC 任务（`exclude_columns` 剔除 `configuration` / `info` / `error_message` / `refresh_sql` / `token,token_hash,token_salt`）、5 个物化刷新配置与 `05_数仓元数据域` 数据集（`ds:2026120400000002101`~`2105`）。
  - **ontology-service Flyway**：`V3__20261204_dw_ontology_seed.sql` 建模 5 个概念类（`DwDatasource` / `DwDataset` / `DwSyncTask` / `DwMaterializedTable` / `DwPublishedApi`）、45 个属性、3 条关系（`BELONGS_TO_DATASOURCE` / `SYNC_FROM` / `PUBLISHES_DATASET`）、5 条数据绑定与 6 个 Action。
  - **ai-agent-service Flyway**：`V14__20261204_register_data_warehouse_tools.sql` 注册 6 个 `dw_*` REST 工具，并在 `PlatformToolExecutor` 补齐 `data-warehouse` 目标服务路由。

### 全量数据集 AI 智能元数据与本体分组/条件搜索打通（2026-12-04，ADV-182）

- `data-warehouse` `V5__20261204_backfill_all_dataset_ai_intelligence.sql` 补齐全部 22 个活跃数据集的 `dw_dataset_digest`、`dw_dataset_field_meta` 与 `dw_dataset_recommend`（`recommended_filters` / `recommended_dimensions` / `recommended_metrics` / `recommended_time_field`）。
- `InternalOntologyController` 新增 `/internal/ontology/dataset-intelligence`，并在 `/internal/ontology/preview-objects` 支持 `filterSpecs` / `groups` / `metrics` / `orders`；`ontology-service` `semantic-context` 暴露 `datasetIntelligence`；`ai-agent-service` `V15__20261204_register_dw_ai_query_tools.sql` 注册 `dw_ai_query` / `dw_ai_recommend` / `dw_ai_digest` / `dw_ai_schema` 并升级 `ontology_preview_objects` 入参契约。
- `ai-agent-service` `V16__20261204_register_dw_dataset_list_and_fields_tools.sql` 补齐 `dw_ai_datasets`（GET，由 `PlatformToolExecutor` 支持 GET 查询参数）与 `dw_ai_dataset_fields`；`ontology-service` `V4__20261204_dw_dataset_actions.sql` 为 `DwDataset` 绑定全部 6 个动作（`dw_dataset_list` / `dw_dataset_fields` / `dw_dataset_digest` / `dw_dataset_schema` / `dw_dataset_recommend` / `dw_dataset_query`），发布快照 `v1.7.0-dw-dataset-actions`（ADV-183）。
- `ai-agent-service` `V17__20261204_bind_dw_agent_and_skills.sql` 创建 `dw-dataset-analytics-sop`（8 工具）与 `dw-ops-governance-sop`（11 工具）两项 `PUBLISHED` 技能、创建专家智能体 `dw-data-specialist`（绑定 2 技能 + 17 工具），并更新 `enterprise-supervisor` 委派路由（ADV-184）。
- `ontology-service` `V5__20261204_user_access_summary_action.sql` 补齐 `User.query_user_access_summary`；`AgentOrchestratorService` 允许子智能体通过 `ontology_action_dispatch` 执行已鉴权本体动作；`ai-agent-service` `V18__20261204_enforce_ontology_only_agent_tools.sql` 将 `dw-data-specialist` / `admin-ops-specialist` / `kb-qa-specialist` 及对应 Skill 收口为仅绑定 5 个 `ontology_*` 运行时工具（ADV-185），发布快照 `v1.8.0-ontology-only-governance`。
- `ontology-service` `V6__20261204_ont_action_direct_endpoint.sql` 为 `ont_action` 新增 `target_service` / `http_method` / `endpoint_path` 并回填全部 40 个 `TOOL` 动作直连端点，`OntologyDownstreamClient` / `OntSemanticEngineService` / `OntGovernanceService` 直连下游微服务执行与漂移校验；`ai-agent-service` `V19__20261204_retire_direct_business_tools.sql` 停用 `ai_tool_registry` 冗余直连业务工具，发布快照 `v1.9.0-decoupled-direct`（ADV-186）。

## KB × 数仓双路融合与实体主键桥接（2026-12-06，ADV-246）

- **`kb-service` `V17__kb_entity_recall.sql`**：
  - `kb_wiki_page` 新增列 `entity_type`（`VARCHAR(64) NULL`，对应 Ontology Class code）及索引 `idx_kb_wiki_entity_type (tenant_id, kb_id, entity_type, deleted)`。
  - 新增表 `kb_chunk_entity`（`id, tenant_id, kb_id, doc_id, chunk_id, entity_type, entity_id, id_kind, created_at`），在不改动 Milvus/ES Schema 的前提下支持 chunk 级实体主键回表映射；`id_kind` 取值 `PRIMARY_KEY / CANDIDATE_NAME / HASH`。
- **`ontology-service` `V11__20261206_ont_entity_key_rule.sql`**：
  - 新增表 `ont_entity_key_rule`（`id, tenant_id, class_id, id_strategy, metadata_field, sensitivity, enabled, deleted, created_at, updated_at`），声明 `KnowledgeEntityBinding`（`METADATA / ALIAS_RESOLVE / LLM_EXTRACT`）与敏感度级别（`LOW / MEDIUM / HIGH`）。
- **跨服务内部契约**：
  - `kb-service`：`POST /internal/kb/entity-recall`（`ENTITY_RECALL_MODE` 三路并集召回）、`POST /internal/kb/chunk-entities/upsert`。
  - `ontology-service`：`POST /api/ontology/bindings/entity-key/save`、`GET /api/ontology/classes/{code}/entity-binding`。
  - `data-warehouse`：`POST /internal/ontology/entity-query`（`WHERE <pk> IN (?,…)` 真参数化分批 500 查询）。
  - `ai-agent-service`：`com.aidemo.api.agent.dag`（`AgentExecutionContext`、`AgentEvidence`、`DagPlanner`、`DagExecutor`、`KbNodeExecutor`、`DwNodeExecutor`、`EvidenceAligner`、`SynthesizerService`、`DagOrchestrationFacade`），SSE 新增 `evidence` 事件分轨透传 `rawPayloads`。

## KB RAG 全链路治理统一底座（2026-12-07，V19 / ADV-276）

- **`kb-service` `V19__kb_rag_schema_unification.sql`**：
  - `kb_document`：新增 `topic_key` (`VARCHAR(128)`)、`scope_key` (`VARCHAR(128)`)、`acl_mode` (`VARCHAR(32) NOT NULL DEFAULT 'SPACE_INHERIT'`)；新增索引 `idx_kb_doc_variant (tenant_id, topic_key, scope_key)` 与 `idx_kb_doc_comp_scan (tenant_id, approval_status, sync_status, deleted, updated_at)`。
  - `kb_chunk`：新增 `section_path` (`VARCHAR(512)`)、`topic_key` (`VARCHAR(128)`)、`scope_key` (`VARCHAR(128)`)；新增索引 `idx_kb_chunk_variant (tenant_id, topic_key, scope_key)`。
  - `kb_wiki_page`：新增 `topic_key` (`VARCHAR(128)`)、`scope_key` (`VARCHAR(128)`)；新增索引 `idx_kb_wiki_variant (tenant_id, topic_key, scope_key)`。
  - `kb_async_task`：新增 `lease_expire_at` (`DATETIME(3)`)、`locked_by` (`VARCHAR(128)`)；新增索引 `idx_kb_task_lease (status, lane, lease_expire_at)`。
  - `kb_knowledge_gap`：新增 `query_hash` (`CHAR(64) NOT NULL DEFAULT ''`)、`last_hit_at` (`DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)`)；完成历史重复记录聚合清理后建唯一索引 `uk_kb_gap_tenant_kb_hash (tenant_id, kb_id, query_hash)`。
