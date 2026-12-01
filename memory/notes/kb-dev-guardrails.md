# KB 模块前后端开发与体验治理红线（2026-11-30 复盘固化）

## 1. 为什么此前反复出现规范遗漏
1. **未先核查共享函数签名**：直接凭记忆解构 `@web/shared` 组合式函数（`useFormDirtyGuard` / `useFormSubmitFlow` / `confirmDanger`），导致运行时 `undefined` 报错。
2. **缺少交付前静态红线检查**：ESLint / Stylelint 只查语法，未拦截 URL Query 暴露内部主键 ID、Controller 遗漏 `@OperationLog`、服务遗漏 `logback-spring.xml`、表格操作列未居中等项目专属规范。
3. **业务单一源流未先对齐**：洞察统计未收口到 `APPROVED`、Wiki 管理页多余加了「提交审批/重合成」、文档退回草稿未清理已生成产物。

## 2. 必须遵守的硬性开发与设计规范（Pre-Flight & Post-Flight）
- **先查源码再调用**：使用 `@web/shared` 任何组合式函数或 API 前，先 `read_file` 确认入参与返回值签名。
- **URL 零内部 ID 暴露**：严禁在 `router.push/replace({ query })` 中暴露 `kbId`、`categoryId`、`wikiId` 等雪花主键；跨页定位统一走 `sessionStorage` 一次性 `navContext`（`setKbNavContext` / `consumeKbNavContext`）。
- **搜索栏与按钮统一标准**：
  - 搜索栏统一使用 `filter-bar` + `.ai-filter-actions`（`搜索 (Search)` + `重置 (RefreshRight)`，按钮间距 `8px`，禁止输入直接发请求）。
  - 刷新按钮统一使用 `useRefreshSpin` + `.ai-btn-refresh` + `:icon="Refresh"`（保底 600ms 整圈旋转，禁止 `:loading` 导致半途卡停）。
  - 表格列单行省略（`show-overflow-tooltip`），`操作` 列统一 `align="center"`，操作项 ≤ 4 个直接平铺不折叠「更多」。
- **后端审计与日志完备**：
  - 微服务必配 `src/main/resources/logback-spring.xml`；主类 `@Import(OperationLogAspect.class)`；全部 `*Controller` 必须标注 `@OperationLog`。
  - 洞察与统计聚合 SQL 默认过滤 `deleted = 0 AND approval_status = 'APPROVED'`。
  - 文档退回草稿或删除时，同步软删除关联 `kb_wiki_page`、重置 `sync_status = 'NONE'` 并清理外部索引产物。
- **自动校验**：每次 `kb-service` / `web/apps/kb` 交付前运行 `py -3 scripts/check-kb-standards.py`。

## 3. 文档生命周期与版本链经验（2026-12-01 ADV-156）
- **归档守卫必须全入口覆盖**：`lifecycle != ACTIVE` 要同时拦 update/delete/upload(overwrite)/newVersion 四个入口，只挡审批 PENDING 不够；前端编辑/删除按钮同步按 lifecycle 隐藏，避免前端可点后端 409 的体验割裂。
- **版本链双向追溯**：新版 `supersededBy` 只存向前指针，查完整链需再按 `superseded_by = docId` 反查旧版；SQL 用 `selectPredecessorBySuperseded`，遍历上限 100 防环。
- **重复声明陷阱**：往既有 Vue 页面追加 `saveDoc` 等同名函数前先 `rg` 确认原函数位置，直接补丁会造成 duplicate declaration（ESLint 才暴露，编译期不报）。
- **Mockito 连续 stub 与按参 stub 混用**：`when(mock.selectById(1L, 12L)).thenReturn(v2).thenReturn(v3)` 会把 `(1L, 13L)` 的调用也吞进同一链；不同参数分开 `when`。
