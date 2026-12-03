---
trigger: glob
globs: "web/**/*.vue, web/**/*.ts, web/**/*.tsx, web/**/*.css, web/**/*.scss"
---

# 前端领域规范入口

前端 Vue 3 / TypeScript / 样式相关变更自动挂载。开工前必须通读领域总则与关键细则。

@[前端领域总则](../../docs/standards/frontend/STANDARD.md)

## 黄金样板与共享页面壳（Golden Reference & Shared Shells）

- **唯一黄金样板（Golden Reference）**：`web/apps/kb/src/pages/KbSpaceManage.vue`（`/kb/bases`）为全站列表/管理类页面的唯一标准样板。
- **强制复用共享壳组件**：新建或重构任何业务页面前，**必须先读取黄金样板页与 `@web/shared` 组件清单**，严禁从零手写 `<el-card>` + `<el-table>` + `<el-pagination>` 样板结构：
  - `AiPageShell`：页面容器与页头（集成 `PageHeader`），强制 `--ai-radius-card: 0px` 直角卡片风格；
  - `AiFilterBar`：纯条件驱动筛选栏（无显式搜索/重置按钮），条件变化后 300ms 防抖自动刷新；
  - `AiProTable`：表格工具栏、顶部进度条/骨架屏（禁全屏阻塞遮罩）、空/错状态、操作列收口（集成 `AiTableActions`，桌面最多外露 3 个、窄屏 `<1280px` 最多 2 个，超出进「更多」，并配合 `computeTableActionColumnWidth` 动态定宽）与统一分页条；
  - `AiFormDrawer` / `AiFormDialog`：一级新增/编辑/配置统一使用抽屉（`AiFormDrawer` / `el-drawer`），表格预览/引用明细类弹窗使用 `AiFormDialog` / `el-dialog`；吸底操作栏、脏数据防丢与防连点提交闭环。
- **静态门禁（ESLint + Stylelint）**：业务微应用禁止硬编码色值（`#hex`/`rgb`/`rgba`）、禁止 `:deep(.el-button|el-table|el-card)` 私自覆写样式、禁止直接引入 `ElMessage`/`ElNotification`（统一走 `@web/shared/utils/notify`）。

## 体验体系与抛光强制要求

- **共享底座优先**：动效、科技感层次、5 形态按钮、渐进表单校验、弹窗抽屉、表格/AI 交互一律优先消费 `@web/shared/styles/experience.css` 与 `@web/shared/utils/formUX`、`@web/shared/utils/notify`，严禁在业务页重复造轮子。
- **三层多皮肤红线**：`web/packages/shared/src/styles/tokens.css` 严守 L1 字面色 → L2 `--ai-*` → L3 `--el-*`，禁止循环引用或硬编码颜色破坏 `ocean-blue` / `national-green` / `html.dark` 换肤。
- **专属抛光 Skill**：页面质感升级、表单/弹窗/表格/AI 流式交互抛光时，必须读取并执行 `.agent/skills/frontend-experience-polish/SKILL.md` 的 8 步流水线。

## 同域细则索引（按需查阅）

- [Vue 开发](../../docs/standards/frontend/vue-development.md)
- [TypeScript](../../docs/standards/frontend/typescript.md)
- [前端组件](../../docs/standards/frontend/frontend-components.md)
- [CSS](../../docs/standards/frontend/css.md)
- [API 请求](../../docs/standards/frontend/api-requests.md)
- [移动端开发](../../docs/standards/frontend/mobile-development.md)

## 本仓强制交互与防渗透红线

1. **禁止 GET 传参及 URL Query 泄露**：严禁使用 `GET` 在 URL Query 中传递业务/筛选/ID 参数（统一使用 `POST` + JSON Body），同时严禁使用 `router.push/replace({ query })` 在地址栏拼接业务参数，跨页上下文一律走内存态（如 `navContext` / Pinia）。
2. **自动筛选、操作列与交互统一规范**：
   - **筛选栏无搜索/重置按钮**：所有列表筛选栏禁止保留「搜索 / 重置」按钮，统一使用条件变化 300ms 防抖自动刷新；手写 `watch` 时**必须**从 `vue` 显式导入 `watch` 与 `onBeforeUnmount` 清理定时器，且仅监听筛选字段（排除 `pageNum`/`pageSize`）。（表单重置、弹窗内参数执行等非列表筛选按钮除外。）
   - **操作列语义、数量与按字长定宽**：所有 `label="操作"` 列必须设置 `align="center"`；按钮图标与文字间距统一为 `6px`；只读/查看用灰黑（`ai-btn-ghost`）、可更改/主操作用蓝色（`ai-btn-ghost--primary`）、删除/高危用红色（`ai-btn-ghost--danger`）；桌面最多外露 3 个（`<1280px` 最多 2 个），超出折叠进「更多」。操作列宽度必须按按钮文字长度与数量动态计算或精准匹配：`AiTableActions` 页面一律使用 `computeTableActionColumnWidth(rows, getRowActions)` 绑定 `:width="actionColumnWidth"`；静态按钮页按按钮数与字数定宽（如单 2 字按钮 `80px`、双 2 字按钮 `130px`、三 2 字按钮 `185px`、含 4 字按钮三项 `210px`），禁止拍脑袋写死过宽或过窄宽度。
   - **无全局阻塞遮罩**：严禁调用全局全屏「处理中，请稍候…」遮罩，统一使用 `.ai-topbar-progress`、按钮 `:loading` 或局部骨架屏，刷新按钮接入 `useRefreshSpin()`。
   - **改动后必做静态导入校验**：修改任何 `.vue`/`.js`/`.ts` 后，构建部署前必须通过 ESLint `no-undef` 检查（杜绝 `watch`、`toRaw`、`notify*` 等漏导导致的运行时白屏）、`npm --prefix web run test:unit` 与 `npm --prefix web run build`。
3. **文档与 Wiki 状态闭环**：Wiki 合成由文档审批通过自动触发，列表页不提供独立「重新合成」与「提交审批」入口；文档退回草稿或归档下线时，前端提示并由后端同步清理关联 Wiki 与检索索引。
4. **文本溢出单行截断**：表格内别名、标签、长标题等字段禁止换行撑高行高，超长统一 `overflow: hidden; text-overflow: ellipsis; white-space: nowrap;`（或 `show-overflow-tooltip`）。
