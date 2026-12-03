---
name: frontend-experience-polish
description: 全站企业级流畅交互与科技感体验抛光流水线。触发词：页面死板、科技感、动效抛光、按钮多形态、表单校验、弹窗抽屉、保存闭环、骨架屏、表格/AI 交互抛光、UX polish、frontend polish、motion、loading skeleton。
---

# frontend-experience-polish

用于对 `ai-demo-v2` 的 Vue 3 + Element Plus 微应用页面进行企业级流畅交互与克制科技感抛光，统一消费 `@web/shared` 共享体验底座，严守三层多皮肤令牌红线（L1 字面色 → L2 `--ai-*` → L3 `--el-*`）。

- **黄金样板对照**：所有列表/管理页抛光前必须先对照 `web/apps/kb/src/pages/KbSpaceManage.vue`（`/kb/bases`），确认页面已切换至 `AiPageShell`、`AiFilterBar`、`AiProTable`、`AiFormDrawer`/`AiFormDialog`，且符合 `--ai-radius-card: 0px` 直角规范及 ESLint/Stylelint 硬门禁。

## 8 步前端抛光流水线

1. **科技感视觉分层**
   - 接入 `@web/shared/styles/experience.css`（含 `motion.css`、`effects.css`、`buttons.css`、`form-feedback.css`、`overlay.css`、`table-ai-ux.css`）。
   - 卡片使用 `.ai-card-tech`（hover 2px 微抬升 + 顶部 1px 微光边线），浮层/页头指标/AI 对话浮层使用 `.ai-panel-glass`，KPI 数字使用 `.ai-kpi-num`（`tabular-nums` 防刷新抖动），运行中状态点使用 `.ai-status-pulse`。

2. **5 形态按钮体系**
   - 主行动：`.ai-btn-primary` / `.ai-btn-glow`（微渐变 + hover 上浮 + active `scale(0.98)` + loading 锁宽）；
   - 次行动：`.ai-btn-secondary`；
   - 表格/行内幽灵操作：`.ai-btn-ghost`（替换裸文字操作）；
   - 危险操作：`.ai-btn-danger-soft`（默认浅红低侵扰，hover 实心红）；
   - 工具栏图标与分段切换：`.ai-btn-icon` / `.ai-segmented`。

3. **4 档分层加载等待与骨架屏**
   - ① 首屏/详情：`el-skeleton` + `.ai-shimmer`，**禁用整页 `v-loading` 白遮罩**；
   - ② 表格翻页/筛选：保留旧数据（`.ai-table-refreshing` 透明度 `0.65`）+ 顶部 `.ai-topbar-progress` 2px 细进度条；
   - ③ 慢请求（>1.5s）/同步/AI 任务：使用 `@web/shared/utils/notify` 的 `createAbortableTask` 展示阶段文案 + 可取消按钮（`AbortController`）；
   - ④ 按钮/开关：仅局部微型 loading。

4. **弹窗抽屉分级与保存闭环**
   - 载体分级：`<= 6` 字段或强确认用 `el-dialog.ai-dialog`（`--sm 480px` / `--md 640px` / `--lg 860px`）；复杂配置/长表单/详情预览用 `el-drawer.ai-drawer`；
   - 表单弹窗默认 `:close-on-click-modal="false"`，接入 `useFormDirtyGuard` 防误关丢稿；
   - 保存闭环使用 `useFormSubmitFlow`：未改动置灰 → 提交中锁宽“保存中…”并锁表单 → 成功短暂 `✓ 已保存`（约 300ms）后优雅关闭并局部刷新 → **失败严禁清空表单**。

5. **优雅渐进式表单校验**
   - 表单加 `.ai-form`：柔和错误光环，**禁止输入错误振动**，错误提示在文档流内流畅向下撑开；
   - 输入中不暴力飘红（仅字数/格式/强度提示），`blur` 或提交时校验，重输入即刻消错；关键字段通过加 `.is-valid`；
   - 提交失败调用 `scrollToFirstFormError(formRef.value)` 平滑滚动并聚焦首个出错字段。

6. **高频表格交互抛光**
   - 表格加 `.ai-table`，操作列最多外露 2~3 个 `.ai-btn-ghost`，其余收进“更多”下拉；
   - 表格操作列必检 `<AiTableActions>`（`@web/shared`）：Priority+ 断点槽位（<1280 外露 1 / 1280~1599 外露 2 / >=1600 外露 3，显式封顶 4）、`priority` 降序填槽、`danger` 高危动作沉底「···」危险隔离区、折叠区仅剩 1 个非高危动作直接外露取消折叠；`···` 强制 `trigger="click"` 严禁 hover，展开时行加 `.is-menu-open` 并抛 `menu-open-change`；禁用项保留并支持 `disabledReason` Tooltip；菜单项禁嵌套 `el-popconfirm`。
   - 勾选行配合 `<Transition name="ai-float-up">` 滑入底部 `.ai-batch-bar`；
   - 筛选区提供 `.ai-filter-chips` + 一键重置 + URL 参数同步；
   - ID/编码字段加 `.ai-copyable` 支持悬浮一键复制并反馈 `✓`。

7. **5 级页面提示与 AI 流式交互**
   - 提示统一走 `@web/shared/utils/notify`：`notifySuccess/Warning/Error/Info`（`grouping: true`）、内联 `ElAlert`、右下角 `notifyLongTask`（`ElNotification`）、低风险 `el-popconfirm` / 高危 `confirmDanger`（列明影响对象）、空/错/无权态带图标+原因+主行动按钮；
   - AI 流式态使用 `.ai-stream-cursor` 脉冲光标、`.ai-think-steps` 折叠步骤条、`.ai-btn-stop-stream` 停止按钮与 `.ai-citation-badge` 引用微标。

8. **键盘效率、多皮肤与无障碍自检**
   - 接入 `useKeyboardShortcuts`（`Ctrl/Cmd + S` 保存、筛选 `Enter` 直查、`Esc` 关闭非脏只读弹层）；
   - 自检：`ocean-blue` / `national-green` / `html.dark` 换肤无硬编码色值、`prefers-reduced-motion: reduce` 生效、`:focus-visible` 焦点环清晰、仅对 `transform` / `opacity` 做动画。

## 共用执行边界

先使用 `project-context-check` 固定上下文；若发现规范缺口使用 `standards-change-proposal`。遵循单会话执行协议（ADV-153，禁止 spawn 子 Agent）与 GitNexus 图谱红线。
