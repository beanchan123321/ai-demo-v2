---
trigger: glob
globs: "web/**/*.vue, web/**/*.ts, web/**/*.tsx, web/**/*.css, web/**/*.scss"
---

# 前端领域规范入口

前端 Vue 3 / TypeScript / 样式相关变更自动挂载。开工前必须通读领域总则与关键细则。

@[前端领域总则](../../docs/standards/frontend/STANDARD.md)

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
2. **搜索/重置/操作列规范**：所有列表筛选栏必须成对提供「搜索」与「重置」按钮（包裹于 `.ai-filter-actions`）；表格中所有 `label="操作"` 列必须设置 `align="center"`；刷新按钮必须接入 `useRefreshSpin()`。
3. **文档与 Wiki 状态闭环**：Wiki 合成由文档审批通过自动触发，列表页不提供独立「重新合成」与「提交审批」入口；文档退回草稿或归档下线时，前端提示并由后端同步清理关联 Wiki 与检索索引。
4. **文本溢出单行截断**：表格内别名、标签、长标题等字段禁止换行撑高行高，超长统一 `overflow: hidden; text-overflow: ellipsis; white-space: nowrap;`（或 `show-overflow-tooltip`）。
