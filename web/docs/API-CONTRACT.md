# 微应用开发契约（v1）

## 1. 技术约束

- Vue 3.5 组合式 API + Element Plus 2.13.7 + Vite 8 + Module Federation。
- 只改自己微应用目录：`web/apps/<appCode>/src/pages/*.vue`、`src/api/*.js`、`src/routes.js`。
- 共享代码一律从 `@web/shared/src` 引入，不复制请求层、令牌、组件。
- 新页面文件放 `src/pages/<Name>.vue` 后自动暴露，无需改 vite 配置。
- 所有列表页统一使用 `useTablePage` + `FilterBar` + `PageHeader` + `StatusTag`，保证交互一致。

## 2. 请求与数据口径（对齐 V1）

```js
import request from '@web/shared/src/request'

// 分页读接口：V2 用 POST + JSON body
export function getUserPage(params) {
  return request({ url: '/admin/user/page', method: 'post', data: params })
}
```

- 成功响应统一 `{ code: 200, message, data }`；`code !== 200` 由拦截器统一提示并 reject。
- 分页 data 形如 `{ records, total, pageNum, pageSize, totalPages }`。
- 查询参数统一 `pageNum / pageSize / keyword / status`，页面内不要拼接环境域名。
- 删除/详情等写操作使用 POST + `{ id }`（V1 URL 去 ID 口径）。
- 登录态由 shell 写入 localStorage；微应用只通过 `getUser() / hasPermission()` 读取。
- 开发态 mock 由 shell 提供（`web/mock`），微应用独立调试时 `/api` 代理到 3000。

## 3. 共享组件

| 组件 | 用途 |
| --- | --- |
| `PageHeader` | 面包屑 + 标题 + 副标题 + 右侧动作插槽 |
| `FilterBar` | 筛选卡片，默认插槽放输入/下拉，触发 search/reset |
| `StatCard` | KPI 卡（数字滚动 + 迷你柱状图 + 趋势） |
| `StatusTag` | 状态胶囊（success/warning/danger/info/ai/neutral） |
| `AiAskBar` | AI 问数条（玻璃拟态 + 扫描光效） |
| `EmptyState` | 空数据占位 |
| `useTablePage(loader, initialQuery)` | `loading/list/total/query/load/reset` |

## 4. 接口清单（mock 与后端契约一致）

### 系统管理（admin-api）

| 方法 | 路径 | 说明 | 关键字段 |
| --- | --- | --- | --- |
| POST | /admin/user/page | 用户分页 | username/realName/phone/email/departmentId/departmentName/roleNames/post/status/lastLoginTime |
| POST | /admin/user/vo | 用户详情 | 同上 |
| POST | /admin/user | 新增用户 | username/realName/phone/email/departmentId/roleIds/post/password |
| POST | /admin/user/update | 编辑用户 | id + 上述字段 |
| POST | /admin/user/delete | 删除用户 | id |
| POST | /admin/user/status | 启停用户 | id/status |
| POST | /admin/user/reset-password | 重置密码 | id/newPassword |
| POST | /admin/role/page | 角色分页 | roleName/roleCode/description/deptId/sortOrder/status/userCount |
| GET | /admin/role/list | 角色下拉 | id/roleName/roleCode |
| POST | /admin/role/save、/update、/delete | 角色增删改 | 同上 |
| GET | /admin/menu/tree | 菜单树 | menuName/menuType/path/component/icon/sortOrder/status/visible/children |
| GET | /admin/permission/page | 权限分页 | permName/permCode/permType/apiPath/menuId/status |
| GET | /admin/dept/tree | 组织树 | deptName/leader/phone/status/children |
| GET | /admin/config | 系统配置 | configs（键值对象）/build |
| POST | /admin/config | 保存配置 | configs |
| GET | /admin/micro-app/enabled | 启用微应用 | appCode/appName/entryUrl/routePrefix/version/status |
| GET | /admin/micro-app/page | 微应用分页 | appCode/appName/version/routePrefix/entryUrl/description/sortOrder/status/updateTime |
| POST | /admin/micro-app/save、/update、/delete、/status | 注册中心维护 | 同上 |

### 日志（admin-log）

| 方法 | 路径 | 关键字段 |
| --- | --- | --- |
| GET | /log/operation/page | module/operation/description/httpMethod/requestUri/executionTime/status/operatorName/ip/createTime |
| POST | /log/operation/detail | id → 全量字段（含 requestParams/errorMsg/requestId） |
| GET | /log/exception/page | exceptionType/message/requestUri/operatorName/ip/createTime |
| POST | /log/exception/detail | id → 含 stackTrace |
| GET | /log/access/page | username/realName/requestUri/httpMethod/result(ALLOWED/DENIED)/reason/ip/userAgent/createTime |

### 数据仓库（data-warehouse）

| 方法 | 路径 | 关键字段 |
| --- | --- | --- |
| GET | /warehouse/datasource/page | name/type/host/port/database/username/status/lastTestTime |
| GET | /warehouse/dataset/page | name/groupName/datasourceName/sqlText/rowCount/status/owner/updateTime |
| GET | /warehouse/sync/page | name/sourceName/targetName/sourceTable/targetTable/syncMode/cron/status/lastRunTime/lastDurationMs/lastRows |
| GET | /warehouse/materialized/page | name/datasetName/refreshMode/cron/status/lastRefreshTime/durationMs/rowCount |
| POST | /warehouse/sync/start、/stop、/restart | { id } → 指令结果 |
| POST | /warehouse/materialized/refresh | { id } → 指令结果 |

### 数据分析（data-bi）

| 方法 | 路径 | 关键字段 |
| --- | --- | --- |
| GET | /bi/panel/page | name/status/published/chartCount/viewCount/owner/folder/updateTime |
| GET | /bi/template/page | name/category/chartCount/usageCount/status/owner/updateTime |

## 5. 页面与路由（必须严格一致）

| appCode | path | 页面组件 | 标题 |
| --- | --- | --- | --- |
| admin-api | /system/user | UserList.vue | 用户管理 |
| admin-api | /system/role | RoleList.vue | 角色管理 |
| admin-api | /system/menu | MenuList.vue | 菜单管理 |
| admin-api | /system/permission | PermissionList.vue | 权限管理 |
| admin-api | /system/dept | DeptList.vue | 组织管理 |
| admin-api | /system/config | SystemConfig.vue | 系统配置 |
| admin-api | /system/micro-app | MicroAppManage.vue | 微服务管理 |
| admin-log | /log/operation | OperationLog.vue | 操作日志 |
| admin-log | /log/exception | ExceptionLog.vue | 异常日志 |
| admin-log | /log/access | AccessLog.vue | 访问审计 |
| data-warehouse | /warehouse/datasource | DatasourceList.vue | 数据源 |
| data-warehouse | /warehouse/dataset | DatasetList.vue | 数据集 |
| data-warehouse | /warehouse/sync | SyncTaskList.vue | 数据同步 |
| data-warehouse | /warehouse/materialized | MaterializedList.vue | 物化表 |
| data-bi | /bi/dashboard | PanelList.vue | 驾驶舱管理 |
| data-bi | /bi/template | TemplateList.vue | 模板管理 |

## 6. 视觉与特效

- 令牌见 `packages/shared/src/styles/tokens.css`：主色 #2563eb、墨色 #0f172a、页面底 #f5f7fa、描边 #e2e8f0、AI #6d28d9。
- 每个页面必须包含：`PageHeader`（标题 + 说明 + 主动作）、`FilterBar`、数据卡片/表格、分页。
- 必须使用特效：`hover-lift` 卡片、`stagger-in` 列表、`shimmer` 加载骨架、`ai-scan` AI 条、状态脉冲。
- 表格列宽紧凑、空值显示 `-`、时间统一 `formatDateTime`、金额/数量用 `formatNumber`。
- 弹窗表单使用 `el-dialog` + `el-form` 校验；提交按钮 loading；删除二次确认。
- 响应式：<=1280 卡片两列，<=900 单列，表格横向滚动。

## 7. 验收

- `npm run dev` 后 shell 3000 可登录并进入每个页面；无控制台报错。
- 每个列表页可查询/重置/分页；至少一个新增或编辑弹窗可打开并提交。
- 独立访问 `http://localhost:<port>/micro/<appCode>/` 页面可渲染。
- 不修改其他微应用、shell、shared、mock 目录。
