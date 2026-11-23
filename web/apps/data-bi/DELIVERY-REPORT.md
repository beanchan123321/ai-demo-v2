# data-bi 驾驶舱管理 / 模板管理 交付报告

> 单元：vue_developer（Frontend） · 日期：2026-11-23 · 服务能力：**数据分析**（Enterprise Intelligence Hub 六大能力之一）
> 任务追踪：ONES **ADV-111**（父单 ADV-6 Frontend，projectID `JVjXfvOqG2jpNYn4`）
> 设计来源：Figma `HMQcM06vmEIs2vjctF2Hjo`，节点 **43:2（驾驶舱管理）**、**44:2（模板管理）**、**70:2（新建驾驶舱弹窗）**、**71:2（从大屏创建模板弹窗）**；自校会话 `0a24c79f-ee3a-411a-ada7-637e3ad09d01`（2026-11-24）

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

## 3. 设计还原度量（Figma get_design_context / get_screenshot 实测值 × Playwright 实测，2026-11-24 自校）

| 指标 | Figma | 实测 |
| --- | --- | --- |
| 43:2 页面底 / 工具栏间距 | #f5f7fa / gap16 | gap 16px |
| 43:2 搜索框 | 220×32 | 220×32（含内嵌 Search 图标） |
| 43:2 排序组 | 130 + gap12 + 78（组宽 220） | sortGap 12px；按钮 搜索/重置 80×32（设计 74，Element Plus 图标+内边距差异） |
| 43:2 卡片 | 312×202 / border #ebeef5 / radius8 | 309×202（滚动条占位）/ rgb(235,238,245) / 8px |
| 43:2 缩略图 / footer | 160 / 310×40 | 307×160 / 40 高 |
| 43:2 已发布角标 | top11 right8（视觉）h20 #f0f9eb/#e1f3d8/#047857 | 40×20 top12 right9（含 1px 边框）12px |
| 43:2 名称 / 图标按钮 | 14 Medium max-w140 / 20×20（图标14） | 14px/500 max-w140px / 20×20（图标14） |
| 43:2 卡片阴影 | 无 | none |
| 44:2 控件顺序/间距 | 创建时间130→降序→搜索200→搜索(带图标)→新建模板→导入模板，8/12 | 一致；搜索按钮带图标、新建模板/导入模板齐全 |
| 44:2 Tab 容器/行 | h67 pt12 pb16 / 行 h40 / 基线 2px #dce6f2 / active #1d4ed8 / 下划线 2px #2563eb 仅文字宽（28） | tab 行 40、基线 2px rgb(220,230,242)、下划线 28px rgb(37,99,235)、首 tab left0 |
| 44:2 卡片 | 312×265 / shadow 0 1px 4px rgba(0,0,0,.08) / radius8 | 309×265 / rgba(0,0,0,0.08) 0px 1px 4px / 8px |
| 44:2 缩略图 | 160 / 152.85deg #131e3a→#1a2a50 | 160 / 深蓝渐变一致 |
| 44:2 名称 / badge | 14 SemiBold / h20 | 14px/600 / 20 高 |
| 44:2 使用按钮 | h24 px11 radius6 #eff6ff/#dbeafe/#1d4ed8 | 48×24 同色一致 |
| 44:2 自建 badge / 删除 | #f4f4f5/#e9e9eb/#64748b / h24 #fef0f0/#fab6b6/#b91c1c | 创建后实测一致（见 §3.1） |
| 70:2 弹窗 | w420 top162 border #dbeafe radius14 p16 shadow 0 12px 32px rgba(15,23,42,.16)；label 100 宽 14px #64748b；字段 名称/创建方式(radio 空白画布选中+通过模板创建)/画布尺寸 1920×1080(推荐)；footer 取消+创建 h32 radius6 | width 420、top 162、radius 14px、border rgb(219,234,254)、shadow 一致；labels 100px/14px ×3；radio 与 select 与设计一致；按钮 取消+创建 60×32 |
| 71:2 弹窗 | w480 同风格 top 同弹窗规范；label 80 宽 12px；字段 模板名称(0/128 计数)/来源大屏(选择大屏)/模板分类(未分类（可选）)；footer 取消/创建 | width 480、top 162、radius 14px、labels 80px/12px ×3、计数 0 / 128、placeholder 一致；按钮 取消+创建 60×32 |

响应式实测：1280 → 2 列（卡片 476×202 / 476×265，缩略图 160，footer 40）；900 → 1 列（卡片 804×202 / 804×265）。断点定义：`@media (width <= 1280px)` → 2 列，`@media (width <= 900px)` → 1 列；移动端无设计稿，900 下「新建大屏」按钮随 flex 布局拉伸为整行宽（既有行为，未擅自改布局）。

### 3.1 自建模板闭环实测

提交「从大屏创建模板」后新增本地卡片（`local-` 前缀）：自建 badge 40×20 rgb(244,244,245)/rgb(233,233,235)/rgb(100,116,139)，删除按钮 48×24 rgb(254,240,240)/rgb(250,182,182)/rgb(185,28,28)，与 71:2 派生色一致；页面显式提示「后端保存接口未接入，已按本地演示创建」，未伪造集成成功。

### 3.2 Figma 调用证据（自校轮，2026-11-24）

| 工具 | nodeId | 关键取值 |
| --- | --- | --- |
| `figma.create_session` | fileKey `HMQcM06vmEIs2vjctF2Hjo` | sessionId `0a24c79f-…`（首轮）、`2fa2eee3-ac1e-451f-9b84-aede5a51ac5b`（复核轮，2026-11-24） |
| `figma.get_metadata` | page 40:6 | 帧清单 43:2 / 44:2 / 70:2 / 71:2 |
| `figma.get_design_context`（skillNames: figma-design-to-code） | 43:2、44:2、70:2、71:2，基线 47:21（Sidebar）、47:147（顶栏 Logo/用户区） | 43:2 gap16/网格 `grid-cols-[312px×5] gap-y-16` 行高 202 / 搜索 `w-[220px] min-h-32 #cbd5e1` / 排序组 `w-[220px] gap-12` / #ebeef5 / 角标 #f0f9eb/#e1f3d8/#047857；44:2 `grid-cols-[312px×5]` 行 265 / tab active #1d4ed8、下划线 #2563eb / 使用按钮 #eff6ff/#dbeafe/#1d4ed8 / 0 / 128 计数 / 未分类；70:2 `w-[420px] pt-[162px] shadow 0 12 32 rgba(15,23,42,.16)` 字段 名称/创建方式/画布尺寸；71:2 `w-[480px]` 字段 模板名称/来源大屏/模板分类；47:21 侧栏头部 h-80、Logo h-34、菜单项 w-215；47:147 顶栏 Logo 文字 h-14 w-136、用户名 h-14 max-w-120 |
| `figma.get_screenshot` | 43:2、44:2、70:2、71:2 | 设计截图 `figma-43-2/44-2/70-2/71-2.png` |
| `figma.get_variable_defs` | 43:2 | brand-500 #2563eb、brand-600 #1d4ed8、brand-50 #eff6ff、brand-100 #dbeafe、ink-900 #0f172a、ink-500 #64748b、radius-lg 14 |
| `figma.get_motion_context` | 70:2 | 无 keyframes（弹窗无动效约束） |

### 3.3 偏差表（节点 | 设计值 | 实现值 | 处理）

| 节点 | 设计值 | 实现值 | 处理 |
| --- | --- | --- | --- |
| 43:2 卡片宽 | 312 | 309（1920 含滚动条） | 1fr 均分滚动条占位，接受 |
| 43:2 搜索/重置按钮 | 74 宽 | 80×32 | Element Plus 图标+内边距，图标已补（Search/Refresh），接受 |
| 43:2 角标 | 视觉 top11 right8 | top12 right9（含 1px 边框） | 与设计像素级一致（外层含边框），接受 |
| 43/44 缩略图 | 设计位图截图 | CSS 迷你仪表盘 / 渐变占位 | 无快照字段，保留真实接口接入后替换点 |
| 70:2 | 「名称」label | 「驾驶舱名称」 | 字段语义更明确，宽度/字号对齐设计 |
| 70:2/71:2 扩展字段 | — | 创建方式/画布尺寸/模板选择/来源大屏 | 设计外扩展，payload 扩展字段提交，不改变既有接口 |
| 编辑弹窗 | 无设计稿 | 复用新建弹窗样式「编辑驾驶舱」 | 保留现状，待设计补充 |
| 移动端 ≤900 | 无设计稿 | 单列 + 工具栏纵向堆叠 | 既有布局，未擅自改 |

### 3.4 390×844 视口验收（主控硬性要求）

| 页面 | docScrollWidth | 横向溢出 | 列数 | 卡片 | 工具栏 |
| --- | --- | --- | --- | --- | --- |
| 驾驶舱管理 | **390**（= 视口） | 无 | 1 | 294×202 | 294×176（内部换行） |
| 模板管理 | **390**（= 视口） | 无 | 1 | 294×265 | 294×154（flex-wrap） |

脚本 `.artifacts/adv111-390.mjs`，日志 `.artifacts/adv111-390.log`，`ERRORS []`；截图 `web/.artifacts/agent-system/ADV-111/figma-selfcheck/impl-dashboard-390.png`、`impl-template-390.png`（同副本存根目录 `.artifacts/agent-system/ADV-111/figma-selfcheck/`）。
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
| ESLint | `npx eslint . --max-warnings 0 --no-cache`（cwd=`web`，全仓 0 warning 口径） | **exit 0**，无任何输出（2026-11-24 复跑，103 条历史告警已不存在；规则未下调） |
| Stylelint | `node node_modules/stylelint/bin/stylelint.mjs "web/apps/data-bi/src/**/*.vue"`（仓库根） | exit 0，无问题 |
| 构建 | `npm run build -w @web/data-bi`（cwd=`web`） | **exit 0**（✓ built in 17.76s）；产物含 `PanelList-BpxSBmeC.css`、`TemplateList-BBFVkm6c.css`。日志中 Module Federation DTS 对 `.vue` 扩展名的 TS6054 提示为 @module-federation/dts-plugin 既有噪音，不影响退出码 |
| 真实页面 | Playwright（headless，shell 3000 + data-bi 3005） | 见下表 |

Playwright 关键断言（全部通过）：`SEARCH_EMPTY_RESET`（空态→重置回 8 条）、`SORT_BY_NAME`、`PREVIEW_DIALOG`、`DELETE_CONFIRM`（确认后卡片数不变）、`CREATE_VALIDATION`、`KEYBOARD_FOCUS`、`TABS`（系统 6 / 自建 0 / 运营 2 / 数据 1 / 监控 2 / 全部 6）、`USE_DIALOG`、`IMPORT_INFO`、`CREATE_CUSTOM_TEMPLATE`（6→7，角标「自建」）、`DELETE_CUSTOM_TEMPLATE`（7→6）。

2026-11-24 自校轮 Playwright 实测（脚本 `.artifacts/adv111-figma-selfcheck.mjs`，注入 mock token 绕过图形验证码登录，1920/1280/900 三档 + 两个弹窗 + 自建模板闭环，`ERRORS []`，日志 `.artifacts/adv111-selfcheck2.log`）：度量见 §3；两个弹窗 top=162 达标；自建模板闭环 badge/删除按钮颜色与 71:2 派生色一致。

截图（设计稿 + 实现，1920/1280/900/390 四档）：`.artifacts/agent-system/ADV-111/figma-selfcheck/` 下 `figma-43-2.png`、`figma-44-2.png`、`figma-70-2.png`、`figma-71-2.png`、`impl-dashboard-1920/1280/900/390.png`、`impl-template-1920/1280/900/390.png`、`impl-template-created-1920.png`、`impl-dialog-dashboard-1920.png`、`impl-dialog-template-1920.png`。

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

- 作者自测已完成（含 2026-11-24 Figma 自校轮：get_design_context/get_screenshot 真值复核、Playwright 三视口度量、两弹窗视觉比对、自建模板闭环、ESLint/构建复跑，全部见 §3 与 §5）。
- **独立验收未执行**：需由未参与实现的 AI Test / Acceptance 复核真实文件、AC 与截图。
- 本次返工未做任何 git add/commit/push，未删除用户文件；ONES ADV-111（uuid `3st1jtGmK7YJ7fD8`）按 SPEC-TASK-MANAGEMENT-10 经「未开始 → 进行中（AvhHsbD1）→ 已完成（QPA9cVou）」流转，最终状态「已完成」。

## 8. Figma 节点 → 代码映射

| Figma 节点 | 代码 |
| --- | --- |
| 43:2 工具栏 | `.bi-toolbar`（`.bi-search` / `.bi-sort-field` / `.bi-sort-order` / 右侧主按钮） |
| 43:2 卡片网格 | `.bi-grid` + `.bi-card`（`.bi-card__thumb` / `.bi-card__badge` / `.bi-card__footer`） |
| 43:2 状态角标 | `.bi-card__badge.is-published` / `.is-draft` |
| 44:2 标题行 | `.bi-toolbar` + `.bi-title` |
| 44:2 分类 Tab | `.bi-tabs` / `.bi-tab`（`role="tablist"` / `role="tab"` / `aria-selected`） |
| 44:2 卡片 | `.t-grid` + `.t-card`（`.t-card__thumb` / `.t-card__body` / `.t-badge--system` / `.t-badge--custom` / `.t-badge--cat`） |
