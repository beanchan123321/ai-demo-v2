# ai-demo-v2 前后端联调测试报告

- 执行日期：2026-11-24（Asia/Shanghai）
- 执行人：主控（/root）组织，前端单元与 E2E 单元交付脚本，主控复跑取证
- 结论：**真实网关 + 真实数据库 + 真实浏览器全链路通过**；HTTP 34/34、浏览器路由 25/25、Mock 契约 296/296、后端单测 226/226、ESLint 0 error、构建 0 error
- 证据目录：`web/.artifacts/e2e-real-run/`（`api-smoke.log`、`run4.log`、截图）、`web/.artifacts/mock-coverage.log`、`web/.artifacts/build.log`

## 1. 测试环境

| 项目 | 值 |
| --- | --- |
| 网关 | http://localhost:18081（admin-gateway → lb://admin-api / admin-auth / admin-log / data-warehouse / data-bi / monitor-service） |
| 登录账号 | `admin / Admin@123`（仅本地运行库重置，仓库 seed 未改） |
| 前端 dev server | 6 个微应用，真实模式（`VITE_USE_MOCK=false`，`VITE_PROXY_TARGET=http://localhost:18081`）：shell 3000、admin-api 3002、admin-log 3003、data-warehouse 3004、data-bi 3005、monitor 3006 |
| 容器 | 13 个全部 healthy：mysql(13306)、redis(16379)、nacos(18848)、rmq-namesrv/broker、admin-api、admin-auth、admin-log、admin-gateway、data-bi、data-warehouse、monitor-service、doris-fe、seatunnel-master |
| 数据源 | 真实 MySQL 库 `sys_user` / `data_warehouse` / `data_bi`（演示数据见 `ops/mysql/init/07-demo-data.sql`） |
| 运行时 | Node v22.14.0、Playwright 1.65.1、Chromium headless、JDK 25、Maven 打包镜像 `ai-v2/*:local` |

真实模式下浏览器不经过任何 mock：`/api/*` 由 shell vite proxy 转发到网关，验证码从 Redis 真实键 `captcha:login:<key>` 读取后完成登录。

## 2. HTTP 接口联调（real-api-smoke.mjs）

命令：

```powershell
cd web
$env:E2E_REDIS_PASSWORD='<redis 口令>'
node e2e/real-api-smoke.mjs
```

结果：**TOTAL 34 / PASS 34 / FAIL 0，EXIT=0**，全部 HTTP 200 且业务码 200。

| # | 方法 | 接口 | 说明 |
| --- | --- | --- | --- |
| 1 | GET | /overview | 首页驾驶舱聚合（本轮新增接口 + 网关路由 + overview:view 权限） |
| 2 | GET | /admin/config/public | 公共配置（登录页 Logo/标题） |
| 3 | GET | /admin/micro-app/enabled | 已启用微应用清单 |
| 4 | POST | /admin/user/page | 用户分页 |
| 5 | POST | /admin/role/page | 角色分页 |
| 6 | GET | /admin/role/list | 角色下拉 |
| 7 | POST | /admin/role-group/page | 角色分组分页 |
| 8 | GET | /admin/role-group/list | 角色分组下拉 |
| 9 | GET | /admin/menu/tree | 菜单树 |
| 10 | POST | /admin/permission/page | 权限点分页 |
| 11 | GET | /admin/permission/list | 权限点下拉 |
| 12 | GET | /admin/dept/tree | 组织树 |
| 13 | GET | /admin/config | 系统配置 |
| 14 | POST | /admin/micro-app/page | 微服务管理分页 |
| 15 | GET | /admin/message/unread-count | 未读消息数 |
| 16 | GET | /log/operation/page | 操作日志 |
| 17 | GET | /log/exception/page | 异常日志 |
| 18 | GET | /log/access/page | 访问日志 |
| 19 | GET | /warehouse/datasource/list | 数据源列表 |
| 20 | GET | /warehouse/datasource/types | 数据源类型字典 |
| 21 | GET | /warehouse/dataset/group/tree | 数据集分组树 |
| 22 | POST | /warehouse/dataset/list | 数据集分页 |
| 23 | GET | /warehouse/sync/list | 同步任务列表 |
| 24 | GET | /warehouse/materialized/config/list | 物化配置列表 |
| 25 | GET | /bi/panel/tree | 大屏目录树 |
| 26 | GET | /bi/panel/my-published | 我发布的看板 |
| 27 | GET | /bi/panel/home | 首页大屏 |
| 28 | GET | /bi/panel/home-scope/list | 首页大屏范围 |
| 29 | GET | /bi/template/list | 模板列表 |
| 30 | POST | /monitor/rule/page | 监控规则分页 |
| 31 | POST | /monitor/channel/page | 通知渠道分页 |
| 32 | GET | /monitor/alert-event/page | 告警事件分页 |
| 33 | GET | /monitor/alert-event/unread | 未读告警数 |
| 34 | POST | /monitor/history/page | 通知历史分页 |

## 3. 浏览器 E2E（real-ui-e2e.mjs）

命令：

```powershell
cd web
node e2e/real-ui-e2e.mjs
```

结果：**TOTAL 25 / PASS 25 / FAIL 0**；全部页面 http4xx=0、consoleErr=0，微应用 remoteEntry 无加载失败。

| 路由 | 渲染行数 | 备注 |
| --- | --- | --- |
| /home | 0 | KPI/驾驶舱为非表格布局，`.dash-grid` 已渲染 |
| /system/user | 10 | 用户列表 |
| /system/role | 10 | 角色列表 |
| /system/role-group | 1 | 真实库仅 1 条 |
| /system/menu | 56 | 菜单树表 |
| /system/permission | 10 | 权限点 |
| /system/dept | 0 | 组织树 + 详情布局（`.el-tree-node` 已渲染） |
| /system/config | 0 | 表单页 |
| /system/message | 10 | 系统消息 |
| /system/micro-app | 5 | 微服务管理（本轮新增菜单） |
| /log/operation | 10 | 操作日志 |
| /log/exception | 10 | 异常日志 |
| /log/access | 10 | 访问日志 |
| /warehouse/datasource | 7 | 数据源 |
| /warehouse/dataset | 7 | 数据集 |
| /warehouse/sync | 2 | 同步任务 |
| /warehouse/materialized | 2 | 物化表 |
| /warehouse/seatunnel | 5 | SeaTunnel 作业 |
| /bi/dashboard | 3 | 大屏列表 |
| /bi/template | 2 | 模板市场卡片（`.t-card`） |
| /monitor/rule | 4 | 监控规则 |
| /monitor/channel | 2 | 默认「发送渠道」页签 |
| /monitor/alert | 4 | 告警事件 |
| /monitor/history | 4 | 通知历史 |
| /monitor/log | 0 | 需 ruleId 上下文，无上下文不发请求（预期） |

## 4. Mock 契约回归（mock-coverage.mjs）

命令（mock 模式另起 shell dev server，避免干扰真实模式）：

```powershell
cd web/apps/shell
$env:VITE_USE_MOCK='true'; npx vite --port 3010
# 另开终端
cd web
$env:MOCK_BASE='http://localhost:3010/api'
node e2e/mock-coverage.mjs
```

结果：**端点 156/156 覆盖，请求 220 次，断言 296/296 PASS，FAIL 0**，与既有基线一致。本轮补齐了告警事件字段 `siteRead/siteReadTime/alertType/notificationContent/triggerTime`，mock 与真实契约的字段差异已收窄。

## 5. 后端单测

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-25'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
mvn -q -pl api/admin-api,api/monitor-service -am test -DskipITs
```

结果：**surefire 30 个 suite、226 个用例、0 失败 0 错误 0 跳过**（admin-api 24 suite / monitor-service 6 suite），EXIT=0。覆盖本轮新增的 `MicroAppController`、`OverviewController`、Logo 上传与 `SysConfig` 改造。

## 6. 前端质量门禁

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| ESLint | `npx eslint . --max-warnings 0` | 0 error / 0 warning |
| 生产构建 | `npm run build` | 6 个 workspace 全部 built，EXIT=0 |
| Stylelint（如启用） | `npm run lint:css` | 未在本轮变更 CSS token，沿用既有结果 |

构建期 `[ Module Federation DTS ]` 的 TS6054 提示为既有噪声（DTS 插件尝试用 tsc 收集 `.vue` 文件），不影响产物生成。

## 7. 本轮联调修复项

| 问题 | 根因 | 处理 |
| --- | --- | --- |
| `GET /api/overview` 404 | 网关无该路由 | `gateway/admin-gateway/src/main/resources/application.yaml` 增加 `admin-overview` 路由到 `lb://admin-api` |
| `GET /api/overview` 403 | 缺权限点 | `ops/mysql/init/06-micro-app.sql` 增加 `overview:view`（`/api/overview`）并授予 role_id=1；role_permission 主键改为 `MAX(id)+ROW_NUMBER()` 避免冲突 |
| 授权后仍 403 | Redis 权限快照未失效 | 清理 `auth:permissions:*` 缓存键后复测通过 |
| SeaTunnel 作业类型显示英文 | 前端只识别 `CDC` | 改为 `JOB_TYPE_MAP` 并做大小写归一（cdc_sync/cdc/etl_transform/batch） |
| 告警事件「已读」列恒空 | mock 字段 `read` 与契约 `siteRead` 不一致 | 统一为契约字段并补齐 `siteReadTime/alertType/notificationContent/triggerTime` |
| BI 模板页 E2E 计 0 行 | E2E 只统计表格行/面板卡片，模板是 `.t-card` 卡片 | E2E 统计口径补 `.t-card`，复跑后 2 行 |

## 8. 数据口径说明（非缺陷）

- `/bi/template`：接口返回 2 条（`bi_panel_template` 2 行），页面以卡片渲染，已确认 2 张卡片。
- `/monitor/channel`：页面默认停留在「发送渠道」页签，`channelRole=SEND` 过滤后为 2 条；库内共 4 条（含系统消息收件渠道与停用的钉钉渠道），切到「接收渠道」页签可见其余记录。
- `mysql -N` 终端输出中文显示为 `????` 属客户端字符集问题，库内数据正常。

## 9. 未闭环与风险

1. `admin` 密码仅在本地运行库重置为 `Admin@123`，仓库 seed 未改，交付环境需按正式口令策略初始化。
2. Logo 目前以 data URL 存 `system.logo` 配置项，属过渡方案，待对象存储接入。
3. monitor-service 的 Nacos 配置未创建（`monitor-service.yaml` 不存在），运行走本地 `application.yaml` 兜底；多环境部署前需补配置。
4. RocketMQ starter 2.3.6 仅完成连通性验证，未做吞吐/堆积压测。
5. Spring Cloud Alibaba 2025.1.0.0 对 Boot 4.2 无官方适配声明，属已知风险点。
6. BI 模板/看板后端无分页接口（`tree`/`list` 全量返回），前端本地分页；数据量增长后需补服务端分页。
7. `applyTemplate` 仅覆盖 `panelStyle/panelData`，不替换图表定义，与「整屏套用」预期仍有差距。
8. mock 数据仍有少量字段与真实契约不一致（数据源 type 大小写、同步任务 status 大写等），页面已做归一兼容，后续统一以契约文档为准。

## 10. 复跑清单

```powershell
# 0. 中间件与后端
docker compose -f ops/docker-compose.yml --env-file ops/.env up -d
docker ps --format '{{.Names}}	{{.Status}}'

# 1. 真实模式前端（6 个微应用，一个终端）
cd web
$env:VITE_USE_MOCK='false'; $env:VITE_PROXY_TARGET='http://localhost:18081'; npm run dev

# 2. HTTP 联调
$env:E2E_REDIS_PASSWORD='<redis 口令>'; node e2e/real-api-smoke.mjs

# 3. 浏览器 E2E
node e2e/real-ui-e2e.mjs

# 4. mock 契约回归（另起 3010）
cd apps/shell; $env:VITE_USE_MOCK='true'; npx vite --port 3010
cd ../..; $env:MOCK_BASE='http://localhost:3010/api'; node e2e/mock-coverage.mjs

# 5. 质量门禁
npx eslint . --max-warnings 0
npm run build
```

