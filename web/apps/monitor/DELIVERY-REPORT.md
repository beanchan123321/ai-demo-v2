# 监控管理微应用交付报告（ADV-118）

- 日期：2026-11-24
- 归口：ONES ADV-118（父单 ADV-6，uuid 3st1jtGmLErh8HRB）
- 能力归属：企业智能中枢 · 智能监控（口径见根 AGENTS.md「项目定位」）
- 写域：web/apps/monitor/**（未改动 shell / packages / mock / package.json / 其他 apps / v1）

## 1. 交付范围

新建 Vue 3 + Vite 微应用 `@web/monitor`，五个页面 + 路由 + 请求层 + 状态复用 composable：

| 文件 | 内容 |
| --- | --- |
| package.json / vite.config.js / index.html / tsconfig.json | 工程骨架，appCode=monitor，dev 端口 3006 |
| src/main-standalone.js | standalone 入口；router base /micro/monitor/；redirect 路由（无 component）单独映射，避免 .replace 抛错（本次修复） |
| src/routes.js | 5 路由 + /monitor 重定向 |
| src/App.vue / src/styles/monitor.css | 视觉基线；窄视口（≤560px）取消 Element Plus 固定列 sticky，表格从首列横向滚动（本次修复） |
| 五个页面 script setup | 统一 import ../styles/monitor.css，保证 shell 远程加载（MF 只暴露页面模块）时样式生效（本次修复） |
| src/api/monitor.js | V1 全部接口 + dataset/user + fetchAllPages |
| src/utils/monitor.js | 标签、归一、解析、掩码、校验 |
| src/composables/useMonitorTable.js | 300ms 延迟 loading、AbortController 竞态取消、三态、sessionStorage 查询记忆 |
| src/pages/RuleList.vue | Figma 65:2 |
| src/pages/ChannelList.vue | Figma 66:2 |
| src/pages/HistoryList.vue | Figma 67:2 |
| src/pages/AlertEventList.vue | Figma 68:2 |
| src/pages/LogList.vue | Figma 69:2，hero 69:131 |
| scripts/visual-check.mjs | Playwright 1920/390 五页截图 + 溢出断言 |

## 2. Figma 节点映射

| 页面 | Figma 节点 |
| --- | --- |
| 监控规则 | 65:2 |
| 通知渠道 | 66:2 |
| 通知历史 | 67:2 |
| 告警事件 | 68:2 |
| 执行记录 | 69:2（hero 69:131） |
| 视觉基线参照 | 47:21 / 47:147 / 47:281 / 47:350 |

关键数值对照：内容 padding 24；卡片间距 16；r12；边框 #e2e8f0；筛选卡 #66（描边 #cbd5e1）；控件高 32；表头/行 40；表头 #f5f7fa / 12px；单元格 14px；胶囊 20 高 / r4 / padding 0 7 / 12px；主按钮 #2563eb / 32 / r6；分页 46/34；告警详情 680、通用详情 800、规则编辑 700、渠道 600；hero padding 24/28、r14、渐变 白→#f0fdf4、eyebrow 11px tracking 1.5、标题 22px、统计 52/r10/#ecfdf5。

> 说明：本会话 Figma MCP 工具不可用（unsupported call），以上映射与数值为前序会话已读取的设计值，未能在本次重新取图核对。

## 3. V1 交互同步清单

- 300ms 延迟 loading + 三态（加载骨架 / EmptyState / 错误重试）
- AbortController 竞态取消 + 防重入
- 删除二次确认；编辑态关闭 dirty 确认
- 分页 layout total, sizes, prev, pager, next, jumper；size-change load(true)
- 空值显示 `-`；时间统一格式化
- 权限按钮 hasPermission('monitor:xxx:yyy') 不渲染（非隐藏）
- session 查询条件记忆（sessionStorage）
- 执行记录页双模式：无 ruleId 显示全部规则执行记录（页头标注「全部规则执行记录」，空态「暂无监控日志」）；带 ruleId 保持规则下钻过滤（空态「该规则暂无执行记录」）（主控 2026-11-24 指令，本次修复）

## 4. mock 缺口（不阻塞前端交付，需后端/mock 补齐）

- channel toggle / test
- alert detail / delete / batch-delete / export / read
- dataset / fields
- monitor log 真实 ruleId / ruleName / durationMs
- notifyHistory 缺 channelType / triggerValue / expectedValue / notificationContent / errorMessage
- /monitor/log/page 只按 keyword 过滤，忽略 ruleId
- /monitor/history/page 只按 keyword 匹配 ruleName/recipient，不支持 channelType/sendStatus

## 5. 自测证据

| 命令 | 目录 | 退出码 |
| --- | --- | --- |
| npx eslint apps/monitor --max-warnings 0 | web | 0 |
| npx vite build | web/apps/monitor | 0（产物含 5 页 chunk + remoteEntry.js） |
| node scripts/visual-check.mjs | web/apps/monitor | 0（10 张截图，全部 pageVisible，390 scrollWidth===390） |
| shell 3000 实测 /monitor/log | 1920 rows=22 total=22 stat 右置；390 scrollWidth=390；console error=0（仅 data-warehouse 远程 502 与本单元无关） |
| shell 3000 下钻 /monitor/log?ruleId=501 | 应用内点击「执行记录」：标题带规则名、返回按钮可见 |

已知 shell 侧问题（非本单元写域，转主控）：直接刷新带 query 的微应用 URL（如 /monitor/log?ruleId=501）会被 shell NotFound 兜底重定向到 /home（isRouteRegistered(rawPath) 含 query 匹配失败），应用内路由跳转不受影响。

截图目录：`web/.artifacts/agent-system/monitor/figma-selfcheck/`（rule/channel/alert/history/log × 1920/390）。

本地验证服务：shell 3000（带 mock，PID 20560）+ monitor 3006；POST http://localhost:3006/api/monitor/history/page 返回 code 200 / total 18，确认 /api 代理正常。

## 6. 未覆盖项 / 风险

- Figma MCP 本次不可用，未能重新取图核对设计稿（沿用前序已读数值）。
- Module Federation DTS 在构建时报 TS6054（.vue 扩展名不支持），非致命，构建成功；属 MF 插件已知噪音，未处理。
- 未做真实后端联调（全部经 shell 3000 mock）。
- 无页面/组件单元测试脚本（web 工程未配置 vitest，未擅自引入新依赖；待主控确认是否补建）。

## 7. 待主控事项

- workspace install / web/package-lock.json 需确认是否链接 @web/monitor（写域受限未改根 package.json）。
- shell 已注册 monitor 菜单与远程入口（AdminLayout.vue），无需改动。
- mock 缺口第 4 节转后端/mock 单元。
- ADV-118 完成后由独立验收复核（本报告作者自测，非唯一验收依据）。
