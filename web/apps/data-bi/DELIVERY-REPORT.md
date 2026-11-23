# data-bi 驾驶舱管理 / 模板管理 交付报告

> 单元：vue_developer（Frontend） · 日期：2026-11-23 · 服务能力：**数据分析**（Enterprise Intelligence Hub 六大能力之一）
> 任务追踪：ONES **ADV-111**（父单 ADV-6 Frontend，projectID `JVjXfvOqG2jpNYn4`）
> 设计来源：Figma `HMQcM06vmEIs2vjctF2Hjo`，节点 **43:2（驾驶舱管理）**、**44:2（模板管理）**；会话 `d50cbd9b-ebf1-465e-ae34-da1d21e5bb3b`

## 1. 交付范围

| 文件 | 变更 | 说明 |
| --- | --- | --- |
| `src/pages/PanelList.vue` | 重写 | 驾驶舱管理对齐 43:2：紧凑筛选行 + 5 列卡片网格（312×202） |
| `src/pages/TemplateList.vue` | 重写 | 模板管理对齐 44:2：标题行 + 6 分类 Tab + 5 列卡片网格（312×265） |
| `src/api/bi.js` | 沿用 | 分页 GET 用 `params`，写操作 POST + body，写接口 `silent` 由页面给出可读反馈 |
| `src/routes.js` | 沿用 | `/bi/dashboard`、`/bi/template` |

写域之外的文件（shell、shared、mock、其他 app、构建配置）未修改。

## 2. 与旧版差异

| 项 | 旧版 | 本次 |
| --- | --- | --- |
| 页头 | PageHeader + StatCards + AiAskBar | 移除（Figma 无此结构），改为单行紧凑工具栏 |
| 视图切换 | 卡片/表格双视图 | 仅卡片网格（Figma 只有网格） |
| 列表密度 | 4 列 + 表格分页常驻 | 5 列网格；分页仅在 `total > pageSize(50)` 时出现 |
| 卡片结构 | 缩略图 + 名称 + 描述 | 缩略图（160px）+ 角标 + 名称 + 元信息 + 操作区 |
| 模板分类 | 无 | 6 Tab：全部 / 系统模板 / 自建模板 / 运营看板 / 数据概览 / 监控大屏 |
| 模板卡片编辑 | 每卡「编辑」 | 按 Figma 移除；保留「使用」，「自建」额外提供「删除」 |

## 3. 设计还原度量（Playwright 实测，1920×1080）

| 指标 | Figma | 实测 |
| --- | --- | --- |
| 侧边栏宽 | 248 | 248 |
| 主内容起始 x | — | 280 |
| 工具栏高 | 32 | 32 |
| 驾驶舱网格列数 | 5 | 5 |
| 驾驶舱卡片 | 312×202 | 309×202（受 1fr 均分影响） |
| 驾驶舱缩略图高 | 160 | 158 |
| 模板网格列数 | 5 | 5 |
| 模板卡片 | 312×265 | 309×265 |
| 模板缩略图高 / 底色 | 160 / 深蓝渐变 | 160 / 深蓝渐变（已确认） |
| 模板 Tab 行高 | 40 | 40 |
| 已发布角标底色 | `#f0f9eb` | `rgb(240,249,235)` |
| 卡片圆角 | 8 | 8 |

响应式实测：1280 → 2 列（卡片 476×202 / 476×265）；900 → 1 列（620×202 / 620×265）。断点定义：`@media (width <= 1280px)` → 2 列，`@media (width <= 900px)` → 1 列。

## 4. 状态与交互覆盖

两个页面均实现：加载骨架屏、空态（EmptyState + 「重置筛选」）、加载失败（错误块 + 重试）、分页（>50 才出现）、竞态保护（`loadSeq` 序号，旧响应丢弃）、时间与空值兜底（`-`）。

驾驶舱管理：搜索/重置、排序（名称/更新时间）×（升/降）、新建大屏（名称校验 ≤50 字）、编辑、预览弹窗、更多菜单（发布 / 删除）、发布与删除二次确认（含影响说明：删除后图表配置不可恢复、已发布链接失效）、表单脏关闭确认、卡片可聚焦（键盘 `Enter` 打开预览，`aria-label` 如「预览驾驶舱 AI 能力看板」）。

模板管理：标题 + 分类 Tab（`role="tablist"`）、排序/顺序/搜索/重置、新建模板（名称 + 分类双校验）、使用模板（预填「模板名 + 驾驶舱」，含说明文案，取消不产生请求）、自建模板删除（二次确认）、导入模板（提示「导入模板接口待接入」，不伪造成功）。

## 5. 质量证据

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| ESLint | `node node_modules/eslint/bin/eslint.js apps/data-bi/src/pages apps/data-bi/src/api apps/data-bi/src/routes.js`（cwd=`web`） | exit 0，0 error，103 条 `vue/max-attributes-per-line` warning（仓库既有风格告警，未下调规则） |
| Stylelint | `node node_modules/stylelint/bin/stylelint.mjs "web/apps/data-bi/src/**/*.vue"`（仓库根） | exit 0，无问题 |
| 构建 | `npm run build -w @web/data-bi`（cwd=`web`） | exit 0；产物含 `PanelList-*.css`、`TemplateList-*.css`，确认样式已编译 |
| 真实页面 | Playwright（headless，shell 3000 + data-bi 3005） | 见下表 |

Playwright 关键断言（全部通过）：`SEARCH_EMPTY_RESET`（空态→重置回 8 条）、`SORT_BY_NAME`、`PREVIEW_DIALOG`、`DELETE_CONFIRM`（确认后卡片数不变）、`CREATE_VALIDATION`、`KEYBOARD_FOCUS`、`TABS`（系统 6 / 自建 0 / 运营 2 / 数据 1 / 监控 2 / 全部 6）、`USE_DIALOG`、`IMPORT_INFO`、`CREATE_CUSTOM_TEMPLATE`（6→7，角标「自建」）、`DELETE_CUSTOM_TEMPLATE`（7→6）。

截图：`.artifacts/figma-43-2.png`、`.artifacts/figma-44-2.png`（设计稿）、`.artifacts/bi-dashboard-1920.png`、`.artifacts/bi-template-1920.png`、`.artifacts/bi-dashboard-1280.png`、`.artifacts/bi-template-1280.png`、`.artifacts/bi-dashboard-900.png`、`.artifacts/bi-template-900.png`、`.artifacts/bi-preview-1920.png`、`.artifacts/bi-template-use.png`、`.artifacts/bi-delete-confirm.png`、`.artifacts/bi-template-custom.png`。

## 6. 集成依赖与限制（未测/未通过项）

| 项 | 现状 | 影响 |
| --- | --- | --- |
| 列表读接口 | 页面调用 `GET /bi/panel/page`、`GET /bi/template/page`；当前仅由 `web/mock/vite-plugin-mock.js` 提供数据 | 后端 `api/data-bi` 实际暴露的是 `/api/bi/panel/tree`、`/api/bi/template/list`，**未做真实后端联调** |
| 写接口 | mock 无写 handler；后端虽有 `/panel/save|update|publish|delete`、`/template/save|delete|use`，但路径/字段口径与前端 `/bi/*` 未对齐 | 新建/编辑/发布/删除/使用均为**本地演示状态**，页面显式提示「后端 xx 接口未接入」，不报集成通过 |
| 导入模板 | 无对应接口 | 点击仅提示「导入模板接口待接入」 |
| 模板类型 | 后端 `BiPanelTemplate` 无 `templateType` 字段 | 「系统/自建」按 `templateType` 或本地 `local-` id 推断，接后端后需以真实字段替换 |
| 卡片缩略图 | 驾驶舱无快照字段 | 用 CSS 迷你仪表盘示意，非真实渲染截图 |
| 控制台噪音 | `data-warehouse` 远程模块 502（该 dev server 未启动） | 既有 shell 问题，与本次页面无关，未处理 |

## 7. 验收状态

- 作者自测已完成（上表证据）。
- **独立验收未执行**：需由未参与实现的 AI Test / Acceptance 复核真实文件、AC 与截图。
- 本仓库 `web/` 目录当前整体未纳入 git 跟踪；本次未做任何 git add/commit/push（未获授权）。

## 8. Figma 节点 → 代码映射

| Figma 节点 | 代码 |
| --- | --- |
| 43:2 工具栏 | `.bi-toolbar`（`.bi-search` / `.bi-sort-field` / `.bi-sort-order` / 右侧主按钮） |
| 43:2 卡片网格 | `.bi-grid` + `.bi-card`（`.bi-card__thumb` / `.bi-card__badge` / `.bi-card__footer`） |
| 43:2 状态角标 | `.bi-card__badge.is-published` / `.is-draft` |
| 44:2 标题行 | `.bi-toolbar` + `.bi-title` |
| 44:2 分类 Tab | `.bi-tabs` / `.bi-tab`（`role="tablist"` / `role="tab"` / `aria-selected`） |
| 44:2 卡片 | `.t-grid` + `.t-card`（`.t-card__thumb` / `.t-card__body` / `.t-badge--system` / `.t-badge--custom` / `.t-badge--cat`） |
