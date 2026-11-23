# admin-api 补页交付报告（角色组管理 / 系统消息）

Agent：vue_developer；ONES：ADV-117（父单：系统管理微应用 admin-api 七页面前端实现，归口 ADV-6）；缺陷复验：ADV-119；execution_mode：STANDARD；日期：2026-11-24。

## 1. 交付文件

- 新建 `src/pages/RoleGroupList.vue`（角色组管理：Figma 53:2）
- 新建 `src/pages/SystemMessageList.vue`（系统消息：Figma 56:2）
- 新建 `src/api/roleGroup.js`（V1 api/roleGroup.js 同口径迁移，7 个端点）
- 新建 `src/api/systemMessage.js`（V1 api/systemMessage.js 同口径迁移，6 个端点）
- 追加 `src/routes.js` 两条路由（`/system/role-group`、`/system/message`），未改动他人条目

## 2. Figma 证据（fileKey HMQcM06vmEIs2vjctF2Hjo）

工具：MCP `create_session` → `get_metadata`（几何）→ `get_design_context`（skillNames=figma-design-to-code, vue）→ `get_screenshot`。截图与设计稿存档 `web/.artifacts/agent-system/admin-api-extra/figma-selfcheck/`（figma-53-2.png、figma-56-2.png）。

### 角色组管理 53:2（页面标题·角色组管理，name=「角色组管理 - 企业智能中枢」）

| 设计值 | 实现值 | 结果 |
| --- | --- | --- |
| 页头标题「角色组管理」/ 描述「聚合角色能力，简化批量授权」，页头块 68 | 同文案；PageHeader 高 68 | 一致 |
| AI 栏 72（SmartInput 44 高、右按钮 104×40；页头按钮 136×40 bg #eff6ff border #cbd5e1 radius 6 gap 6 px 12） | AiAskBar 72 / header-ai-btn 136×40 | 一致 |
| 提示行 18：「表格支持横向滚动，查看完整字段与操作」 | 同文案 12px | 一致 |
| 筛选卡 68：关键字 220 宽 / 所属单位 200 宽 / 搜索 102×32 / 重置 76×32 | FilterBar 68 基线 | 一致 |
| 表格卡：工具条 32（新建 74×32 #2563eb / 删除 88×32）；表头 40 bg #f5f7fa；行高 40，行分隔 #f1f5f9 | 同值实现 | 一致 |
| 列宽 50/220/202/186/248/80/80/264/260（总 1590，卡片内容 1574，横向滚动） | el-table 同列宽，fixed right 操作列 | 一致 |
| 状态胶囊 24 高 px9 radius4，正常 #ecfdf5/#047857 | StatusTag 同样式 | 一致 |
| 操作：查看/编辑/首页驾驶舱/删除，删除 #b91c1c | 同四项；首页驾驶舱 disabled+tooltip | 偏差见 §5 |
| 分页外框 46 / 内层 34 / 页码 32×32，「共 1 条」+「10条/页」+「前往 x 页」 | 同布局 | 一致 |

### 系统消息 56:2（name=「系统消息 - 企业智能中枢」）

| 设计值 | 实现值 | 结果 |
| --- | --- | --- |
| 页头「系统消息」/「集中处理平台消息与协作提醒」，AI placeholder「例如：帮我梳理系统消息的处理方式」 | 同文案 | 一致 |
| 筛选卡 66：状态/类型 130 宽 select + 搜索 102×32 / 重置 76×32 / 全部已读 104×32 / 清空消息 104×32 / 删除 76×32 | FilterBar + extra 槽同值 | 一致 |
| 表格卡：表头 40 bg #f5f7fa；列宽 46/60/744/110/90/140/170/80/150（总 1590） | 同列宽 | 一致 |
| 空态「暂无数据」60 行高 | EmptyState 占位 + 引导动作 | 一致 |
| 分页外框 46 / 内层 34 | 同布局 | 一致 |

### 特效（任务要求）

入场 rise-in 行级 stagger（≤4 行）、卡片/行 hover（行 hover var(--brand-50)）、骨架 shimmer 微光、按钮 hover brightness、未读点 pulse；全部包在 `prefers-reduced-motion: reduce` 降级内，不改变 Figma 版式。

## 3. V1 交互同步（字段/动作口径）

- 角色组：关键字+所属单位筛选、新建/编辑弹窗（groupName ≤50、groupCode \w+ ≤50、roleIds 异步回显、description ≤500、排序/状态）、批量删除+行删除二次确认（列明影响）、详情弹窗含组内角色表、行级 busy 互斥、dirty 关闭保护。
- 系统消息：状态/类型筛选、全部已读（unreadCount=0 禁用）、清空消息（canClear 权限）、勾选/单条删除二次确认、删空回退上一页、行点击查看并标已读、级别 INFO/WARN/HIGH、来源码字典（terminal-monitoring/VIDEO_DETECTION/monitor-service）。
- 差异（有意）：V1 表单权限用 ensurePermission 弹窗拦截；V2 按现有基线 `hasPermission` + 无权限不渲染（INTERACTION-SPEC §5），权限码保持 `role-group:*`、`sys-message:*`。

## 4. 状态与可达性

加载（骨架 + 表格局部 loading + useTablePage 150ms 防闪烁 + 竞态 seq 守卫）/ 空（EmptyState 引导重置）/ 错误（el-alert + 重试）；删除/停用二次确认；按钮 loading+防重入；空值 `-`；时间统一 formatDateTime；弹窗 62vh 滚动 + 底部固定；键盘：Enter 搜索、Esc 关弹窗、图标按钮 aria-label。

## 5. 已知偏差与待主控接入项

1. **首页驾驶舱绑定**（角色组操作列）：依赖 data-bi 的 panel/home-scope 接口，非本单元写域，按钮 disabled + tooltip「BI 首页驾驶舱绑定接口待接入」。主控接入后移除 disabled。
2. **功能权限只读预览**（V1 编辑弹窗）：依赖 getMenuTree + getRoleMenus（后者 admin.js 未封装），本版未渲染预览树。需主控补 `/admin/role/menus` 封装后恢复。
3. **消息变更广播**：V1 有 messageEvents（顶栏铃铛未读同步）；V2 shell 侧未注册该事件，本页只自刷未读数。需主控/shell 接事件源。
4. **TERMINAL_RESTART 重启按钮**：依赖 terminalMonitoring 接口，未渲染（fail-closed），接入后按 V1 凭证有效期逻辑补。
5. **Mock 数据**：现有 mock 已覆盖 role-group page/list、message page/unread-count（自检截图有数据）；建议补 message delete/read/read-all/clear 与 role-group create/update/delete/detail 的 mock 便于交互回归；mock 返回的 message 记录缺 msgType/source/readFlag 字段，页面已做兜底（类型默认通知、状态默认未读），mock 补字段后展示更完整。
6. **侧栏菜单**：需在 shell 侧栏（他人写域）登记「角色组管理」（/system/role-group，role-group:view）与「系统消息」（/system/message，sys-message:view）。

## 6. 自测结果

- `npx eslint apps/admin-api --max-warnings 0`（web/）：**exit 0**（含新增 4 文件 + routes.js）
- `npx vite build`（web/apps/admin-api）：**exit 0**；构建日志中 Module Federation DTS 的 .vue 扩展名告警为存量环境问题，与本次改动无关。
- Playwright 自检（`.artifacts/agent-system/admin-api-extra/shellcheck.mjs`，exit 0）：**登录 shell 3000 后**在 1920×1080 与 390×844 逐页测量；两页 390 视口 `documentElement.scrollWidth === 390`，表格滚动容器 `scrollWidth 1590 > clientWidth 260`，9 个表头列宽保持 Figma 原值。截图：`figma-selfcheck/rolegroup-1920.png`、`message-1920.png`、`rolegroup-390.png`、`message-390.png`（独立目录同时存设计稿 figma-53-2.png / figma-56-2.png）。

### 6.1 缺陷修正（ADV-119，2026-11-24）

**首次自测环境错误**：首版 390 断言跑在 3002 独立端口（`selfcheck.mjs`，无 shell 侧栏/顶栏宽度约束），未覆盖 shell 内真实布局，导致主控复核发现 `/system/message` 在 390 视口 `scrollWidth=667`。已改用 shell 3000 登录后逐页断言（`shellcheck.mjs`），旧 3002 脚本结论作废。

修复（仅改 SystemMessageList.vue / RoleGroupList.vue）：

1. 表格外层新增 `.table-scroll { overflow-x: auto }`，`.el-table { min-width: 1590px }`（两页列宽合计均为 1590，与 Figma 一致）；滚动发生在容器内，不再撑破 document。
2. ≤900px：筛选条 actions 与表格工具条 `flex-wrap: wrap`，按钮行自适应换行。
3. ≤900px：分页 `justify-content: flex-start; flex-wrap: wrap`，jump 左移清零，分页在 260 宽内容区换行为两行（实测高 86）。

复验数据（shell 3000，390×844）：

| 页面 | documentElement.scrollWidth | 表格宽 | 滚动容器 client/scroll | 表头列宽 |
| --- | --- | --- | --- | --- |
| 角色组管理 | 390 | 1590 | 260 / 1590 | 50/220/202/186/248/80/80/264/260 |
| 系统消息 | 390 | 1590 | 260 / 1590 | 46/60/744/110/90/140/170/80/150 |

1920 复测：两页表格宽 1590、滚动容器 1574（与 Figma 53:2/56:2 的 1590 vs 1574 一致），页头/筛选/卡片几何未回退；筛选卡 1608、分页 x=297 宽 1574。

## 7. 独立验收说明

本报告为作者自测证据，交付未做独立复核（STANDARD 模式）；请 acceptance/ai_test 按上表抽验 Figma 几何与 390 视口断言。
