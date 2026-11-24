# API 契约地图（v2 前端 ↔ 后端 Controller）

> 状态：2026-11-24 主控核对。用途：前端任何请求路径必须先在本文件或后端 Controller 里找到对应映射，禁止自造路径。
> 事实源：后端 @RequestMapping / @PostMapping 注解；V1 参考仓库 C:\Users\Administrator\IdeaProjects4\ai-demo（只读）。

## 0. 总规则

1. 后端 Controller 的类级前缀已含 /api，例如 /api/warehouse/dataset；前端 request 的 baseURL 已含 /api，因此前端写 /warehouse/dataset/xxx。
2. 分页/列表类接口在 V1 与 v2 后端普遍是 POST + body，不是 GET + query。前端把 list 写成 GET page 是本轮 33 个 404 的主因。
3. 新增、编辑统一走 save/add/update；不存在 add 的模块不要假设，先查 Controller。
4. 详情接口是 POST + body（id），不是 GET /{id}。
5. 校验接口叫 validate / validate/saved，不是 test。

## 1. 管理端（admin-api / admin-auth / admin-log）

| 能力 | 前端路径 | 后端映射 | 说明 |
| --- | --- | --- | --- |
| 登录 | /auth/login | admin-auth | 已接通 |
| 菜单树 | /admin/menu/tree | AdminMenuController | 已接通 |
| 菜单保存 | /admin/menu/save | 同上 | 本轮接线 |
| 菜单删除 | /admin/menu/delete | 同上 | 本轮接线 |
| 组织树/保存/删除 | /admin/dept/** | AdminDeptController | 本轮接线 |
| 权限点 | /admin/permission/** | AdminPermissionController | 本轮接线 |
| 角色分配（菜单/用户/权限） | /admin/role/** | AdminRoleController | 本轮接线 |
| 用户列表/状态/重置密码 | /admin/user/** | AdminUserController | 本轮接线 |
| 用户导入/导出 | /admin/user/import、/export | 同上 | 本轮接线 |
| 系统配置读取 | /admin/config/public | AdminConfigController | 登录页 Logo 用 |
| Logo 上传 | /admin/config/logo | 新增（本轮） | multipart，png/jpeg/webp，≤100KB |
| 操作日志 | /log/** | admin-log | 已接通 |

## 2. 数据仓库（data-warehouse）

| 能力 | 真实后端路径 | 常见错误写法 |
| --- | --- | --- |
| 数据源列表 | POST /warehouse/datasource/list | GET /warehouse/datasource/page |
| 数据源新增 | POST /warehouse/datasource/add | 正确 |
| 数据源校验 | POST /warehouse/datasource/validate | POST /warehouse/datasource/test |
| 数据源表清单 | POST /warehouse/datasource/tables | — |
| 数据集列表 | POST /warehouse/dataset/list | GET /warehouse/dataset/page |
| 数据集新增 | POST /warehouse/dataset/save | POST /warehouse/dataset/add |
| 数据集详情 | POST /warehouse/dataset/detail | — |
| 数据集预览 | POST /warehouse/dataset/preview | — |
| 同步任务列表 | GET /warehouse/sync/list | GET /warehouse/sync/page |
| 同步任务新增 | POST /warehouse/sync/create | POST /warehouse/sync/add |
| 全量重启 CDC | POST /warehouse/sync/restart-all-cdc | POST /warehouse/sync/restart |
| 物化表列表 | GET /warehouse/materialized/config/list | GET /warehouse/materialized/page |
| 物化表新增 | POST /warehouse/materialized/config/add | POST /warehouse/materialized/add |
| 物化表详情 | POST /warehouse/materialized/config/detail | — |

## 3. 数据分析（data-bi）

| 能力 | 真实后端路径 |
| --- | --- |
| 图表 | /api/bi/chart/** |
| 看板 | /api/bi/panel/** |
| 会议看板 | /api/bi/meeting-board/** |
| 收藏 | /api/bi/favorite/** |
| 筛选器 | /api/bi/filter/** |
| 权限 | /api/bi/permission/** |
| AI 分析 | /api/bi/ai/** |
| 模板 | /api/bi/template/** |

BI 是唯一不参考 V1 界面的微应用，但接口契约仍以后端 Controller 为准。

## 4. 监控（monitor-service）

monitor-service 为 2026-11-24 从 V1 机械移植并已在本地容器（ai-v2-monitor-service:8091）跑通；下表为 curl 实测结果，不是推断。

| 能力 | 真实方法 + 路径 | 备注 |
| --- | --- | --- |
| 规则分页 | POST /monitor/rule/page | body 分页查询 |
| 规则详情 | POST /monitor/rule/detail | body {id} |
| 规则新增 | POST /monitor/rule | 无 /add 后缀 |
| 规则更新 | POST /monitor/rule/update | — |
| 规则删除 | POST /monitor/rule/delete | — |
| 规则执行/启停/计数重置 | POST /monitor/rule/execute、/toggle、/reset-notification-count | — |
| 渠道分页 | POST /monitor/channel/page | — |
| 渠道详情/新增/更新/删除 | POST /monitor/channel/detail、/、/update、/delete | 新增是根路径 POST |
| 渠道测试 | POST /monitor/channel/test | — |
| 渠道启停 | POST /monitor/channel/toggle | **不是 /status** |
| 告警分页 | GET /monitor/alert-event/page | 分页这里是 GET |
| 未读告警 | GET /monitor/alert-event/unread | GET |
| 告警详情/删除/批量删除 | POST /monitor/alert-event/detail、/delete、/batch-delete | — |
| 告警导出 | POST /monitor/alert-event/export | POST 导出，不是 GET 下载 |
| 告警已读/全部已读 | POST /monitor/alert-event/read、/read-all | — |
| 采集日志分页 | POST /monitor/log/page | POST，不是 GET |
| 通知历史分页/详情 | POST /monitor/history/page、/detail | — |
| 指标上报 | POST /monitor/metric/report | — |
| 数据集字段引用 | POST /monitor/refs/by-dataset | — |

结论：监控模块的分页、详情、增删改全部是 POST + body；只有 alert-event 的 page/unread 是 GET。前端把 rule/channel/log 的 page 写成 GET 是早期 404 的直接原因。

## 5. 校验方式

1. 静态比对：node web/.artifacts/tools/api-diff.mjs（前端 api 封装 vs mock 覆盖），MISSING 必须为 0。
2. 契约比对：前端 api/*.js 的每个 url 必须在后端 Controller 注解里存在。
3. 运行时：dev 下逐页点新增/编辑/删除/测试，Network 无 404，console 无 error。
4. 回归：web 根目录 npx eslint . --max-warnings 0；npm run build；playwright 既有用例全绿。

## 6. 已知未闭环

- monitor-service 的 MySQL 表已在本地 sys_user 库执行（6 张 monitor 表 + 种子），容器 healthy 且调度器真实读到 monitor_rule；但 Nacos 侧的 monitor 配置项未建，走本地 application 默认值。
- Logo 存储使用 system.logo 配置项存 data URL，属于过渡方案，后续应换对象存储。
- 真实联调范围：网关 http://localhost:18081 + MySQL/Redis/Nacos/RocketMQ/Doris/SeaTunnel 全量容器；证据见 web/docs/INTEGRATION-TEST-REPORT.md。
- BI 后端无 /api/bi/panel/list，看板列表用 /api/bi/panel/tree；此前 404 属前端自造路径。
