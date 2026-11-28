---
id: STD-UI-UX
status: APPROVED
content_status: COMPLETE
version: 1.3.6
owner: ui_ux_designer
---

# UI/UX领域总则

## 1. 目的和适用范围

官方 Figma 与设计交付。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| UI 视觉 | `docs/standards/ui-ux/ui-visual.md` | UI/UX 与 Figma 交付 |
| UX 设计 | `docs/standards/ui-ux/ux-design.md` | UI/UX 与 Figma 交付 |
| Figma 交付 | `docs/standards/ui-ux/figma-delivery.md` | UI/UX 与 Figma 交付 |
| 页面布局模式 | `docs/standards/ui-ux/page-patterns.md` | UI/UX 与 Figma 交付 |
| 数据表格 | `docs/standards/ui-ux/table.md` | UI/UX 与 Figma 交付 |
| 可访问性底线 | `docs/standards/ui-ux/accessibility.md` | UI/UX 与 Figma 交付 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。设计口径以官方 Figma 设计规范页（HMQcM06vmEIs2vjctF2Hjo，page「00 · 设计规范」）为唯一事实源：本领域细则与其冲突时按 Figma 执行并在同一任务内回写仓库（SPEC-UI-PAGE-PATTERNS-15）。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-UI-VISUAL-01 | 以HMQcM06vmEIs2vjctF2Hjo为唯一设计文件，引用具体页面/节点与版本 | 设计来源可打开且节点匹配任务 |
| SPEC-UI-VISUAL-02 | 色彩、间距、字号、圆角、阴影引用语义令牌，未知值先登记缺口 | 节点变量绑定与代码变量映射 |
| SPEC-UI-VISUAL-09 | 删除/停用等破坏性链接统一引用全局语义危险色令牌，页面不得自定色值 | 颜色来源检索与多页取色比对 |
| SPEC-UI-VISUAL-10 | 按钮按主/次/危险分级并带背景，禁止无背景裸文字动作按钮（操作列 link 除外） | 按钮类型与背景逐项走查 |
| SPEC-UI-VISUAL-13 | 工具栏搜索框与下拉框必须 1px 边框，与输入控件一致 | 样式审查与截图比对 |
| SPEC-UI-PAGE-PATTERNS-10 | 批量导入页必须提供「下载模板」入口与含模板下载/文件上传/结果反馈的导入弹窗 | 入口与弹窗三要素走查 |
| SPEC-UI-PAGE-PATTERNS-11 | 列表页整页骨架统一（侧栏 248/Header 64/主区 pad 24-32/内容列 1608 gap20：标题 68+AI 栏 72+提示 18+工具栏 68+表格卡片 562），弹窗背景复用当页列表最新设计 | 与系统管理基准逐块比对；弹窗背景层截图比对 |
| SPEC-UI-VISUAL-15 | 操作语义统一：主操作 #2563EB 实底/次操作白底 1px 描边/危险操作 #EF4444 实底；行内固定 详情 #64748B、编辑 #1D4ED8、删除 #B91C1C 且无底色；筛选区搜索必须主色实底 | 四类按钮取色与几何逐页核对；同义操作跨页一致 |
| SPEC-UI-PAGE-PATTERNS-12 | 时间范围控件固定 292×32/圆角 6/1px #CBD5E1，日历图标 14 内缩 10，起止各 115，分隔符 10 居中 | 量取尺寸与内部三段宽度；垂直居中不贴边 |
| SPEC-UI-PAGE-PATTERNS-13 | 只读日志类列表卡片操作栏只保留「导出」一个主按钮，禁止刷新/列设置并列常驻 | 操作栏按钮清点；导出结果与筛选一致 |
| SPEC-UI-PAGE-PATTERNS-14 | 详情弹窗 800 宽/圆角 12/遮罩 #0F172A 45%，Header 56、Body 24、键值行 40、标签列 96、Footer 64，分割线左右 24 不通栏 | 量取版式尺寸；长值与堆栈不撑破卡片 |
| SPEC-UI-PAGE-PATTERNS-15 | 与官方 Figma 设计规范页（HMQcM06vmEIs2vjctF2Hjo，page 00）冲突时按 Figma 执行并回写本仓库；同一语义全项目唯一形态与颜色 | 冲突项逐一裁决记录；同语义控件跨页取色一致 |
| SPEC-UI-VISUAL-16 | 成功语义文字固定 #047857；表单普通选项、字段值与描述文字保持中性色，禁止因复用标签样式被染成绿色 | 文本节点按语义取色；普通表单文字中性色 |
| SPEC-UI-PAGE-PATTERNS-17 | 告警详情专用浅色版式（通知历史/告警管理共用）：680/r12、Header 56、Body 20、KPI→四列参数表→单张浅色通知报文卡、Footer 64；禁止深色底/代码行号/代码块/多个下半框/场景预览切换 | 量取版式尺寸与顺序；通知历史与告警管理截图核对；禁止项走查 |
| SPEC-UX-DESIGN-01 | 从用户目标定义主路径、次路径与结束条件，不以菜单数量代表范围 | 每路径关联REQ/AC |
| SPEC-UX-DESIGN-02 | 导航和术语与业务一致，说明当前位置、返回与保留状态 | 可从深链接进入并恢复任务 |
| SPEC-FIGMA-DELIVERY-01 | 使用官方文件并在已知fileKey后先create_session，同任务复用sessionId | 会话与节点链接写入交付记录 |
| SPEC-FIGMA-DELIVERY-02 | 先search_design_system查现有组件/变量，from-scratch再get_libraries | 工具结果证明复用或确实缺失 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [UI 视觉规范](ui-visual.md)：16条规则，ui_ux_designer，ui-design
- [UX 设计规范](ux-design.md)：8条规则，ui_ux_designer，ui-design
- [Figma 交付规范](figma-delivery.md)：8条规则，ui_ux_designer，ui-design
- [页面布局模式规范](page-patterns.md)：17条规则，ui_ux_designer，ui-design
- [数据表格规范](table.md)：8条规则，ui_ux_designer，ui-design
- [可访问性底线规范](accessibility.md)：3条规则，ui_ux_designer，ui-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：需求→页面节点→状态矩阵→开发任务包→实机截图，全部链接回官方文件。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

Figma 回读截图 + 实现界面独立检查；参考 W3C WCAG2.2，待正式设计评审。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

1.3.4 · 2026-11-23 · APPROVED · 对齐告警详情弹窗统一语义并补齐治理链：数据表格规范升 1.2.4（TABLE-05 排序指示器 16×16/7×4/#64748B/1.5px/三态且与标题垂直居中，TABLE-06 列表表格仅 1px #F1F5F9 横向分隔线、无竖边框）；UI 视觉规范升 1.2.3（VISUAL-16 成功语义文字 #047857、普通表单文字中性色）；页面布局模式规范升 1.3.4（PATTERNS-17 告警详情专用 680 浅色版式，PATTERNS-14 仅适用于日志详情）；规则总数 658。2026-11-23 Bean 会话「告警管理 · 告警详情弹窗这个也是」、创建时间箭头与表格竖边框问题、发送渠道与规则配置文字语义问题，与 Figma 设计规范页同步，未新增批准记录。

1.3.3 · 2026-11-23 · APPROVED · 页面布局模式规范升 1.3.2：新增 SPEC-UI-PAGE-PATTERNS-16（存量页面数据仓库/监控告警按系统管理基准同标准升级；语义色唯一并禁用旧主题残留色与旧标签底色；状态标签四档固定；面包屑当前项 #1D4ED8、分隔图标 #2563EB；排序图标仅时间列；空值「-」取 #94A3B8；固定短值列居中、长文本按列宽换行并以「…」截断；#E2E8F0 / #F1F5F9 / #CBD5E1 三档描边不得混用）。来源：Bean 2026-11-23 会话（数据仓库、告警管理同样按这套标准进行设计升级）。

1.3.2 · 2026-11-23 · APPROVED · UI 视觉规范升 1.2.2：SPEC-UI-VISUAL-13 补齐分页每页条数/跳页输入与页面顶部 AI 搜索栏容器描边令牌（1px #CBD5E1，禁止 #E2E8F0）；SPEC-UI-VISUAL-15 补齐导出图标口径（导出固定 Export 16px 前置、主操作白色/次操作 #475569，禁止 Plus 与占位图形；下载模板用 Export 图形、导入用 Import 图形）。2026-11-23 Bean 会话指出「导出的按钮还是没按设计规范给与导出的图标」「搜索栏存在边框缺失」，与 Figma 设计规范页同步，未新增批准记录。

1.3.1 · 2026-11-23 · APPROVED · 页面布局模式规范升 1.3.1，按 Figma 实做校准 SPEC-UI-PAGE-PATTERNS-14 详情弹窗版式：容器 800×594（操作）/ 800×712（异常），Header 56、Body 内边距 20·24、Footer 64；元信息改带格线表格（标签列 112、四列 112·262、通栏行承载描述与请求接口）；代码块改深色 #0F172A、标题栏 36、JetBrains Mono 12.5·21 带行号；异常详情顺序改为「元信息 → 请求参数 → 异常堆栈」；页脚改「复制完整日志」次操作 +「关闭」主操作；删除「布局风格」切换，仅保留带格线表格一套版式。2026-11-23 Bean 会话指示参照 HTML 参考稿重构详情弹窗、宽高按原来的、异常日志参数在上异常在下，未新增批准记录。
1.3.0 · 2026-11-23 · APPROVED · 对齐官方 Figma 设计规范页并以其为冲突裁决基准：UI 视觉规范升 1.2.1（新增 SPEC-UI-VISUAL-15 操作语义与按钮分层令牌、筛选区搜索主色实底；SPEC-UI-VISUAL-13 补齐输入类控件 1px #CBD5E1 白底、筛选输入 32/r4、智能搜索 44/r8、禁止 #E2E8F0 与双层描边）；页面布局模式规范升 1.3.0 改写 03（搜索/重置紧跟筛选组左对齐）并新增 12 时间范围控件、13 只读日志页仅导出、14 详情弹窗版式、15 Figma 冲突裁决；数据表格规范升 1.2.3（排序仅时间类字段、操作列固定 详情→编辑→删除 三色语义）；组件库规范升 1.1.0 新增 09 可复用交互组件清单。2026-11-23 Bean 会话指示「两边冲突按 Figma 设计规范执行」，未新增批准记录。
1.2.2 · 2026-11-23 · APPROVED · 页面布局模式规范升 1.2.0 新增 SPEC-UI-PAGE-PATTERNS-11（列表页整页骨架统一：侧栏 248/Header 64/主区 pad 24-32/内容列 1608 gap20 与五个标准块尺寸，弹窗背景复用当页列表最新设计）；数据表格规范升 1.2.2（TABLE-06 行高 40px、单元格单行省略不撑高、弹窗克隆层归一）。2026-11-23 Bean 会话确认日志管理整页按系统管理标准改造口径，未新增批准记录。
1.2.1 · 2026-11-23 · APPROVED · 数据表格规范升 1.2.1：空值占位符与同列文本使用相同左右内边距（8px）与对齐方式，禁止贴单元格边缘。2026-11-23 Bean 会话确认占位符边距口径，未新增批准记录。
1.2.0 · 2026-11-23 · APPROVED · 数据表格规范升 1.2.0：空值占位统一半角「-」（次要色、随列对齐），固定值列居中且单行，单元格按列宽展示、放不下时单行省略号+tooltip。2026-11-23 Bean 会话确认空值占位与固定值列显示口径，未新增批准记录。
1.1.0 · 2026-11-23 · APPROVED · 收编系统管理页面视觉修正口径：UI 视觉规范新增 SPEC-UI-VISUAL-09~14，页面布局模式规范新增 SPEC-UI-PAGE-PATTERNS-10，数据表格规范 SPEC-UI-TABLE-01 补充危险色令牌引用、SPEC-UI-TABLE-05 补充排序指示器边界。2026-11-23 Bean 会话确认系统管理页面视觉修正口径生效；来源为 Bean 会话指示，未新增批准记录。
0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED；2026-11-21 设计缺口收编批准新增页面布局模式/数据表格/可访问性底线三份细则（ADV-12-APPROVAL-20261121-DSG，并入 docs/agents/approvals/ADV-12-approved.json）。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


