---
id: STD-UI-UX
status: APPROVED
content_status: COMPLETE
version: 1.2.2
owner: ui_ux_designer
---

# UI/UX领域总则

## 1. 目的和适用范围

官方 Figma 与设计交付。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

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
| SPEC-UX-DESIGN-01 | 从用户目标定义主路径、次路径与结束条件，不以菜单数量代表范围 | 每路径关联REQ/AC |
| SPEC-UX-DESIGN-02 | 导航和术语与业务一致，说明当前位置、返回与保留状态 | 可从深链接进入并恢复任务 |
| SPEC-FIGMA-DELIVERY-01 | 使用官方文件并在已知fileKey后先create_session，同任务复用sessionId | 会话与节点链接写入交付记录 |
| SPEC-FIGMA-DELIVERY-02 | 先search_design_system查现有组件/变量，from-scratch再get_libraries | 工具结果证明复用或确实缺失 |

## 5. 推荐实施顺序与依赖

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [UI 视觉规范](ui-visual.md)：14条规则，ui_ux_designer，ui-design
- [UX 设计规范](ux-design.md)：8条规则，ui_ux_designer，ui-design
- [Figma 交付规范](figma-delivery.md)：8条规则，ui_ux_designer，ui-design
- [页面布局模式规范](page-patterns.md)：11条规则，ui_ux_designer，ui-design
- [数据表格规范](table.md)：8条规则，ui_ux_designer，ui-design
- [可访问性底线规范](accessibility.md)：3条规则，ui_ux_designer，ui-design

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：需求→页面节点→状态矩阵→开发任务包→实机截图，全部链接回官方文件。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

Figma 回读截图 + 实现界面独立检查；参考 W3C WCAG2.2，待正式设计评审。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

1.2.1 · 2026-11-23 · APPROVED · 数据表格规范升 1.2.1：空值占位符与同列文本使用相同左右内边距（8px）与对齐方式，禁止贴单元格边缘。2026-11-23 Bean 会话确认占位符边距口径，未新增批准记录。
1.2.0 · 2026-11-23 · APPROVED · 数据表格规范升 1.2.0：空值占位统一半角「-」（次要色、随列对齐），固定值列居中且单行，单元格按列宽展示、放不下时单行省略号+tooltip。2026-11-23 Bean 会话确认空值占位与固定值列显示口径，未新增批准记录。
1.1.0 · 2026-11-23 · APPROVED · 收编系统管理页面视觉修正口径：UI 视觉规范新增 SPEC-UI-VISUAL-09~14，页面布局模式规范新增 SPEC-UI-PAGE-PATTERNS-10，数据表格规范 SPEC-UI-TABLE-01 补充危险色令牌引用、SPEC-UI-TABLE-05 补充排序指示器边界。2026-11-23 Bean 会话确认系统管理页面视觉修正口径生效；来源为 Bean 会话指示，未新增批准记录。
0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED；2026-11-21 设计缺口收编批准新增页面布局模式/数据表格/可访问性底线三份细则（ADV-12-APPROVAL-20261121-DSG，并入 docs/agents/approvals/ADV-12-approved.json）。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


