---
id: STD-UI-UX
status: APPROVED
content_status: COMPLETE
version: 1.4.0
owner: ui_ux_designer
---

# UI/UX领域总则

## 1. 目的和适用范围

官方 Figma 与设计交付。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| UI 视觉 | `docs/standards/ui-ux/ui-visual.md` | Figma节点与语义令牌 |
| UX 设计 | `docs/standards/ui-ux/ux-design.md` | 主次路径与反馈优先级 |
| Figma 交付 | `docs/standards/ui-ux/figma-delivery.md` | session与设计系统检索 |
| 页面布局模式 | `docs/standards/ui-ux/page-patterns.md` | 四类页面模式与页头规范 |
| 数据表格 | `docs/standards/ui-ux/table.md` | 操作列对齐与截断tooltip |
| 可访问性 | `docs/standards/ui-ux/accessibility.md` | 键盘可达与文案直白规则 |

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

1.4.0 · 2026-12-01 · APPROVED · 数据表格规范升 1.3.0：新增 Priority+ 自适应表格操作列规范，落实断点策略（<1280 外露 1 槽 / 1280~1599 外露 2 槽 / >=1600 外露 3 槽，显式封顶 4）、高危动作沉底隔离、「···」强制 click 触发与行高亮、防无意义折叠兜底、禁嵌套 el-popconfirm 与禁用项 disabledReason Tooltip；统一消费共享组件 `<AiTableActions>` 与纯计算函数 `computeTableActionLayout`，frontend-experience-polish 同步纳入表格抛光必检项。

1.3.4 · 2026-11-23 · APPROVED · 对齐告警详情弹窗统一语义并补齐治理链：数据表格规范升 1.2.4（TABLE-05 排序指示器 16×16/7×4/#64748B/1.5px/三态且与标题垂直居中，TABLE-06 列表表格仅 1px #F1F5F9 横向分隔线、无竖边框）；UI 视觉规范升 1.2.3（VISUAL-16 成功语义文字 #047857、普通表单文字中性色）；页面布局模式规范升 1.3.4（PATTERNS-17 告警详情专用 680 浅色版式，PATTERNS-14 仅适用于日志详情）；规则总数 658。2026-11-23 Bean 会话「告警管理 · 告警详情弹窗这个也是」、创建时间箭头与表格竖边框问题、发送渠道与规则配置文字语义问题，与 Figma 设计规范页同步，未新增批准记录。

更早版本历史见 Git 历史与本批准链 docs/agents/approvals/ADV-12-approved.json；实质修改建立新 DRAFT。
