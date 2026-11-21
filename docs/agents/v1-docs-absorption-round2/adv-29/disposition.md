# ADV-29 逐份判定与条款对照（disposition）

- 任务：ADV-29 图表与可视化设计方向吸收残留复核
- 输入源：v1 docs/02-design/CHART_DESIGN.md（CHT-01～05）、docs/03-interaction/DATA_VIZ_INTERACTION.md（VIX-01～05），严格只读
- 对照基线：v2 已生效规范（docs/standards/ 全部 APPROVED 文件，以批准记录绑定的内容摘要为准）
- 判定日期：2026-11-21；执行模式 STANDARD

## 1. 判定口径

- 吸收（增量）：条款含可迁移工程规则，v2 已生效规范无对应覆盖，按 STANDARDS-CHANGE 起草 DRAFT 提案。
- 已被覆盖：v2 已生效规范已有对应条款，环境绑定差异不计为增量。
- 仍参考：条款与方法论有价值但 v2 已有等价或更通用口径，不立提案。
- 不迁移：条款整体属 v1 环境绑定或历史项目状态，无可迁移规则。
- 覆盖度分级：完全（规则语义等价，仅措辞差异）/ 大部分（主体覆盖、有子句残留）/ 部分（相邻条款，核心义务未覆盖）/ 无（无任何对应条款）。

## 2. CHART_DESIGN.md 逐条判定

### CHT-01 壳层图表 chrome 参数化（强制）

- 判定：吸收（增量）。
- 理由：v1 要求管理页 ECharts 的中性 chrome（坐标轴、网格线、文字、tooltip 底色）通过图表主题机制从设计令牌注册，禁止组件内写死；v2 design-system 域（design-tokens.md 8 条、component-library.md 8 条）无任何图表主题注册条款。SPEC-DESIGN-TOKENS-01/02 管语义令牌优先与命名，SPEC-UI-VISUAL-02 管设计稿色值绑定令牌，均止于 CSS 变量与 Figma 映射层面，未约束图表库运行时主题接入这一落地机制。
- v2 对照：SPEC-DESIGN-TOKENS-01（相邻，部分）、SPEC-UI-VISUAL-02（相邻，部分）。
- 建议去向：design-system 域新细则 SPEC-DESIGN-CHARTING（见 proposals/ADV-29-PROP-CHARTING.md）。

### CHT-02 BI 画布色不迁移（强制）

- 判定：吸收（增量）；其中「BI 编辑器大文件受控债务」面已被 SC-003 覆盖。
- 理由：条款拆两面。受控债务面（BI 编辑器大文件禁止新增业务逻辑）已被 SPEC-DATA-WAREHOUSE-13 完整吸收。作品层豁免面（BI 画布默认色板属作品层主题数据、不纳入令牌迁移改造、发布观感与设计态一致）未被任何 v2 规范覆盖：SPEC-DESIGN-TOKENS 无豁免域登记条款，catalog 中 data-warehouse 域也无此口径。
- v2 对照：SPEC-DATA-WAREHOUSE-13（大部分，覆盖债务面）、SPEC-DESIGN-TOKENS-01（无，相邻）。
- 建议去向：并入 SPEC-DESIGN-CHARTING 提案（作品层豁免与令牌治理边界）。

### CHT-03 告警/状态色语义（强制）

- 判定：吸收（增量）。
- 理由：v1 要求图表内告警等级色与页面徽标同一语义映射、全主题一致，在线/离线等状态含义不得用序列色板默认顺序表达。v2 相邻条款：SPEC-UI-VISUAL-05（状态不能仅靠颜色，双编码）管 UI 组件；SPEC-INTERACTION-STATE-FEEDBACK-06（状态到文案/颜色/图标映射收敛表）管状态机呈现；两者均不约束图表数据序列色的语义化。data-warehouse 域 DW-12 管筛选器交互不管配色。图表是数据色语义的主要载体，缺口属实。
- v2 对照：SPEC-UI-VISUAL-05（相邻，部分）、SPEC-INTERACTION-STATE-FEEDBACK-06（相邻，部分）。
- 建议去向：SPEC-DESIGN-CHARTING 提案。

### CHT-04 色板使用（强制）

- 判定：吸收（增量）。
- 理由：同图序列色上限（≤7 色超出改分组/分面）、语义固定序列手动指定顺序色、渐变/面积填充透明度统一量级、禁止高饱和撞色堆叠，均为纯图表视觉规则。v2 全库关键词扫描（色板、序列色、撞色、渐变）无任何对应条款。
- v2 对照：无（SPEC-UI-VISUAL-02/04 管页面色彩令牌与对比度，不涉及数据序列色板）。
- 建议去向：SPEC-DESIGN-CHARTING 提案。

### CHT-05 数据量约束（强制）

- 判定：吸收（增量）；环境绑定面剥离，汇总层查询面已被 SC-003 覆盖。
- 理由：条款拆三面。a) 千点以上先聚合/采样再渲染——前端图表渲染约束，v2 无对应（performance 域仅 PERF-01～10 压测口径，无前端渲染条款）。b) 趋势统计读预聚合资产而非实时全量聚合——已被 SPEC-DATA-WAREHOUSE-01 及其设计原则（BI 图表不直连源库写复杂实时 JOIN、贴源层禁止供前端图表查询）在架构层面覆盖，属大部分覆盖。c) 容器尺寸变化 resize 监听、实例卸载 dispose——SPEC-VUE-DEVELOPMENT-06（监听和异步请求在卸载/切换时清理）覆盖通用清理义务，但图表实例与容器尺寸重绘的特化约束未覆盖。
- v1 环境绑定：具体快照表名、FPF-04/MON-05/FEC-09 条款引用，剥离不迁移。
- v2 对照：SPEC-VUE-DEVELOPMENT-06（大部分，覆盖通用清理面）、SPEC-DATA-WAREHOUSE-01（大部分，覆盖查询来源面）。
- 建议去向：SPEC-DESIGN-CHARTING 提案（渲染数据量与实例治理条款）。

## 3. DATA_VIZ_INTERACTION.md 逐条判定

### VIX-01 筛选器作用域与联动下钻（强制）

- 判定：已被 SC-003 覆盖（SPEC-DATA-WAREHOUSE-12）；Tooltip 格式子句残留，吸收。
- 理由：DW-12 完整吸收筛选器作用域标识、变更防抖刷新、卡片级加载态、联动下钻返回/重置入口，语义等价。残留：VIX-01 第三子句（所有图表 Tooltip 必须完整展示维度名、精确数值与单位，禁止未格式化长浮点与裸字段名）未写入 DW-12 文本，v2 其他规范亦无对应（SPEC-UI-TABLE-02 管表格 tooltip，SPEC-UI-ACCESSIBILITY-02 管相对时间 tooltip，均非图表数值格式）。
- v2 对照：SPEC-DATA-WAREHOUSE-12（完全，主体）/ 无（Tooltip 格式子句）。
- 建议去向：Tooltip 格式属图表通用规则（管理页与 BI 图表均适用），并入 SPEC-DESIGN-CHARTING 提案，与 CHT 图型选择的「tooltip 必带单位与数据名」合并为一条。

### VIX-02 BI 分享与只读态边界（强制）

- 判定：已被 SC-003 覆盖（SPEC-DATA-WAREHOUSE-11）；只读态前端边界子句残留，吸收。
- 理由：DW-11 完整吸收服务端义务面（分享与发布 API 出口行列权限、分享密码 POST body 不进 URL、发布令牌加盐摘要存储）。残留：查看态与编辑态视觉边界（隐藏编辑/拖拽/删除手柄）、大屏全屏悬浮退出与 ESC 支持、密码校验失败友好重试提示——均为前端交互面，DW-11 未涉及，SC-001 亦无。
- v2 对照：SPEC-DATA-WAREHOUSE-11（大部分，覆盖服务端面）/ 无（只读态前端边界子句）。
- 建议去向：data-warehouse 域 SPEC-DATA-WAREHOUSE 增补 DRAFT（与 DW-11 配套的前端边界条款，见 proposals/ADV-29-PROP-DW-DASHBOARD.md）。

### VIX-03 自动刷新控制与防打扰（强制）

- 判定：已被 SC-001 覆盖（SPEC-INTERACTION-STATE-FEEDBACK-07）。
- 理由：ISF-07 与 VIX-03 逐句对应：上次更新时间与暂停/恢复开关、用户操作中刷新不重置勾选/弹窗/滚动位置、后台标签页暂停轮询切回补刷。v1 环境绑定（document.hidden API、具体页面名、v1 AGENTS 章节引用）已由 SC-001 迁移时剥离。完全覆盖，无残留。
- v2 对照：SPEC-INTERACTION-STATE-FEEDBACK-07（完全）。

### VIX-04 告警分级响应与降噪交互（强制）

- 判定：吸收（增量）。
- 理由：上轮 SC-001 对 DATA_VIZ 只吸收 VIX-03（提案头 source_docs 明确），VIX-04 未入。核对已生效 ISF 九条规则：无任何条款覆盖实时告警三层分流（严重告警右下角固定卡片、同屏堆叠上限与折叠计数、静音/暂停开关、不得遮挡页面操作区；一般告警仅更新角标与列表不强弹窗）。UXP-10 原文的提醒分层原则在 SC-001 中仅由 ISF-06（状态映射收敛表）间接相邻，提醒形态与降噪约束未入。告警详情媒体预览（大图预览带告警框与类型说明、加载失败统一占位禁破图）同样无对应（SPEC-UI-VISUAL-08 管组件状态矩阵，未覆盖媒体占位特化约束）。
- v2 对照：SPEC-INTERACTION-STATE-FEEDBACK-06（相邻，部分）/ SPEC-UI-VISUAL-08（相邻，部分）。
- 建议去向：interaction 域 SPEC-INTERACTION-STATE-FEEDBACK 增补 DRAFT（见 proposals/ADV-29-PROP-ISF-ALERTING.md）。注意：本任务指示的归属清单为 design-system 或 data-warehouse 二域；VIX-04 证据指向 interaction 域（SC-001 同源扩展），已按证据归属起草并在未决点标注偏离，交主控定夺。

### VIX-05 空数据与降级展示（强制）

- 判定：已被 SC-001 与通用 UX 规范覆盖通用义务面；图表空态占位与看板故障隔离子句残留，吸收（拆两处）。
- 理由：通用三态面（加载/空/异常、区分失败与空、失败提供恢复动作、状态完整不闪动）已由 SPEC-INTERACTION-STATE-FEEDBACK-01、SPEC-UX-DESIGN-07、SPEC-UI-VISUAL-08 合力覆盖。残留两面：a) 图表空态特化约束（统一占位说明当前筛选条件下暂无数据 + 可选重置筛选动作，禁止空白画布或报错坐标轴）——ISF-01 未特化到图表渲染层；b) 看板卡片级故障隔离（单图表接口超时/异常仅该卡片内局部错误与重试，严禁单卡片失败导致整个看板崩溃）——无任何 v2 条款覆盖多卡片看板的故障隔离边界。
- v2 对照：SPEC-INTERACTION-STATE-FEEDBACK-01（大部分，通用三态）、SPEC-UX-DESIGN-07（大部分，恢复动作）、SPEC-UI-VISUAL-08（大部分，状态矩阵）/ 无（a、b 特化子句）。
- 建议去向：a 并入 SPEC-DESIGN-CHARTING 提案（图表空态为通用图表规则）；b 并入 data-warehouse 增补 DRAFT（BI 看板卡片健壮性，与 DW-12 卡片级加载态同域）。

## 4. 条款对照总表

| v1 条款 | v2 已生效对照 | 覆盖度 | 判定 | 增量去向 |
| --- | --- | --- | --- | --- |
| CHT-01 壳层图表 chrome 参数化 | SPEC-DESIGN-TOKENS-01/02、SPEC-UI-VISUAL-02 | 部分 | 吸收（增量） | design-system：SPEC-DESIGN-CHARTING-01 |
| CHT-02 BI 画布色不迁移 | SPEC-DATA-WAREHOUSE-13（债务面） | 部分 | 吸收（增量） | design-system：SPEC-DESIGN-CHARTING-02 |
| CHT-03 告警/状态色语义 | SPEC-UI-VISUAL-05、ISF-06 | 部分 | 吸收（增量） | design-system：SPEC-DESIGN-CHARTING-03 |
| CHT-04 色板使用 | 无 | 无 | 吸收（增量） | design-system：SPEC-DESIGN-CHARTING-04 |
| CHT-05 数据量约束 | SPEC-VUE-DEVELOPMENT-06、SPEC-DATA-WAREHOUSE-01 | 部分 | 吸收（增量） | design-system：SPEC-DESIGN-CHARTING-05/06 |
| VIX-01 筛选器与下钻 | SPEC-DATA-WAREHOUSE-12 | 大部分（主体完全） | 已被覆盖；Tooltip 子句吸收 | design-system：SPEC-DESIGN-CHARTING-06 |
| VIX-02 分享与只读态 | SPEC-DATA-WAREHOUSE-11 | 大部分（服务端面完全） | 已被覆盖；前端边界子句吸收 | data-warehouse：SPEC-DATA-WAREHOUSE-15（拟） |
| VIX-03 自动刷新防打扰 | SPEC-INTERACTION-STATE-FEEDBACK-07 | 完全 | 已被覆盖 | 无 |
| VIX-04 告警分级降噪 | ISF-06、SPEC-UI-VISUAL-08 | 部分 | 吸收（增量） | interaction：SPEC-INTERACTION-STATE-FEEDBACK-10（拟，归属待主控确认） |
| VIX-05 空态与降级 | ISF-01、SPEC-UX-DESIGN-07、SPEC-UI-VISUAL-08 | 大部分（通用面） | 已被覆盖；特化子句吸收 | design-system：SPEC-DESIGN-CHARTING-07；data-warehouse：SPEC-DATA-WAREHOUSE-16（拟） |

## 5. 上轮结论核对

- README 第 2 节判定「CHART_DESIGN 有增量（图表配色、轴、图例），后续并入 design-system 或 SC-003」——本轮证实：CHT-01～05 共 5 条均有未被覆盖的真实增量，全部指向 design-system 域图表细则，无需落到 data-warehouse（CHT-05 的查询来源面已被 DW-01 覆盖，不重复立项）。
- README 第 2 节判定「DATA_VIZ 大部分已入 SC-001/SC-003」——本轮证实：VIX-01 主体（DW-12）、VIX-02 服务端面（DW-11）、VIX-03（ISF-07）已覆盖；残留 4 处子句级增量（VIX-01 Tooltip 格式、VIX-02 只读态前端边界、VIX-04 全条、VIX-05 图表空态与故障隔离），其中 VIX-04 为整条级残留。

## 6. 残留增量汇总

1. 图表设计规范缺口（design-system 域）：壳层图表 chrome 参数化、BI 画布作品层豁免、图表语义色映射、序列色板约束、渲染数据量与实例治理、Tooltip 数值格式、图表空态占位——7 条，起草为 SPEC-DESIGN-CHARTING DRAFT。
2. BI 看板健壮性缺口（data-warehouse 域）：卡片级故障隔离、只读态与全屏边界——2 条，起草为 SPEC-DATA-WAREHOUSE 增补 DRAFT（拟 DW-15/16）。
3. 实时告警降噪缺口（interaction 域，偏离任务指示的二字段归属清单）：告警三层分流与媒体预览——1 条，起草为 SPEC-INTERACTION-STATE-FEEDBACK 增补 DRAFT（拟 ISF-10），归属作为未决点交主控。

## 7. 判定说明与边界

- v2 已批准规范正文、catalog.json、index.json、批准记录本轮零修改；全部增量以 DRAFT 提案交付。
- 环境绑定剥离清单：具体业务表名、v1 文件名（editorChartOption.js、biChartRenderers.js、utils/alarmLevel.js）、v1 条款引用（FS-06、FPF-04、MON-05、FEC-09、BIZ-04、DGO-07）、API 路径（/bi/view/:linkId）、DOM API（document.hidden）、v1 AGENTS 章节号、具体业务组件名。剥离后规则语义保持可判定。
- 本轮未修改 proposals/ 目录既有 ADV-12 文件；round2 提案独立成文，由主控统一登记编号与整合。
- verify_agents.py：写入前基线退出码 0（1583 项检查通过）；写入后复验结果见最终报告。
