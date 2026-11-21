---
proposal_id: ADV-29-PROP-CHARTING（正式编号由主控登记）
status: DRAFT
source_agent: tech_writer
task_id: ADV-29
standard_id: SPEC-DESIGN-CHARTING
kind: 新增规范（design-system 领域，owner ui_ux_designer）
current_version: 无（领域新增细则；design-system 领域总则与既有细则保持不变）
source_docs: v1 docs/02-design/CHART_DESIGN.md（CHT-01～04、CHT-05 前端渲染面）、docs/03-interaction/DATA_VIZ_INTERACTION.md（VIX-01 Tooltip 子句、VIX-05 图表空态子句）
problem: v2 design-system 域仅覆盖令牌与组件库复用，无图表专属条款；壳层图表 chrome 参数化、BI 画布作品层豁免、图表语义色映射、序列色板约束、渲染数据量与实例治理、Tooltip 数值格式、图表空态占位七项可迁移规则全部缺位。图表为管理页与 BI 的核心数据载体，缺位导致图表配色与主题脱钩、状态含义借序列色顺序表达、大数据量直渲染等风险无门禁依据。
evidence: v1 CHT-01～05 与 VIX-01/05 原文条款（2026-11-21 全文核验）；v2 覆盖面扫描：design-system 域两份细则与总则无图表条款，全库关键词（色板、序列色、坐标轴、图例、3D、resize、dispose、采样、空态、Tooltip）仅命中表格与无障碍相邻条款，详见 disposition.md 条款对照总表。
impact: ui_ux_designer 图表设计走查、vue_developer 图表实现、acceptance 图表验收各增一组可判定规则；不改任何已生效规范正文，不动 data-warehouse 域既有规则。
verification: 设计走查按规则表逐条核对（chrome 来源、语义映射表、色板计数、空态占位）；实现验收检查图表主题注册代码路径、实例 dispose 与 resize 监听、Tooltip 格式化函数与空态渲染；大数据量用例按聚合/采样前后渲染耗时对照记录，未执行标 NOT_RUN。
migration: 批准后写入 docs/standards/design-system/design-charting.md，catalog/index 增补条目与批准记录，design-system/STANDARD.md 细则清单加引用行；无代码迁移。
owner_review: 待 ui_ux_designer 复核
approval: null
---

# 候选正文：图表设计规范（DRAFT 1.0.0）

---
id: SPEC-DESIGN-CHARTING
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# 图表设计规范

## 1. 目的和适用范围

管理端图表（趋势、对比、占比、分布、实时监控类）的配色治理、语义色映射、色板约束、渲染数据量与实例治理、Tooltip 与空态呈现。触发：新增图表页面或组件、图表主题接入、BI 图表接入、图表配色或数据源调整。责任单元：ui_ux_designer；实现与验收涉及 vue_developer、acceptance。BI 画布与看板的服务端出口、筛选联动、卡片健壮性按 data-warehouse 域规范执行，本规范管视觉与渲染侧。

输入：图表清单、数据序列类型、主题令牌字典、指标口径登记表。输出：图表主题注册说明、语义色映射表、色板选型记录、渲染数据量评估、Tooltip 与空态设计说明。

## 2. 适用技术栈与事实源

前端图表库以根 package.json 实际依赖为准（当前规划 ECharts，接入时在实现中确认版本），设计令牌以 SPEC-DESIGN-TOKENS 为事实源。v1 的具体实现文件与业务表名不迁移；机制按 v2 实际图表封装层落实。BI 画布作品的配色属作品层主题数据，豁免登记见第 4 条规则。

## 3. 设计原则

图表中性 chrome 从设计令牌取值注册，不在组件内写死；业务状态含义走语义色映射，不借序列色顺序表达；色板克制、数据先聚合后渲染；每个规则可对应设计走查项或实现验收项。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DESIGN-CHARTING-01 | MUST | 壳层图表的中性 chrome（坐标轴、网格线、文字、tooltip 底色等）通过图表主题机制从设计令牌注册，随主题联动；禁止组件内写死轴色、字色；数据序列色引用主题色板 | 图表主题注册来源核对；新增硬编码轴色/字色扫描 |
| SPEC-DESIGN-CHARTING-02 | MUST | BI 画布（编辑器产出）的默认色板属作品层主题数据，登记为令牌治理豁免域，不得被令牌迁移改造；发布后的观感必须与设计态一致，豁免清单随主题变更复核 | 豁免登记与发布态截图比对 |
| SPEC-DESIGN-CHARTING-03 | MUST | 图表内告警等级、在线/离线等业务状态色与页面徽标同一语义映射，全主题一致；禁止用序列色板默认顺序表达业务状态含义 | 语义映射表与页面徽标映射一致性核对 |
| SPEC-DESIGN-CHARTING-04 | MUST | 同图序列色 ≤7，超出改分组/分面；语义固定的序列手动指定顺序色；渐变与面积填充透明度统一量级；禁止高饱和撞色堆叠 | 色板计数与透明度走查 |
| SPEC-DESIGN-CHARTING-05 | MUST | 千点以上数据先聚合或采样再渲染；趋势统计读预聚合资产而非实时全量聚合（查询来源同 SPEC-DATA-WAREHOUSE-01）；图表实例监听容器尺寸变化重绘，卸载时销毁实例 | 数据量评估记录；实例清理与竞态检查 |
| SPEC-DESIGN-CHARTING-06 | MUST | 图表 Tooltip 完整展示维度名、精确数值与单位，数值经格式化输出；禁止未格式化长浮点与裸字段名 | Tooltip 格式化走查（含百分比、毫秒、计数样本） |
| SPEC-DESIGN-CHARTING-07 | MUST | 图表无数据渲染统一空态占位（说明当前筛选条件下暂无数据，可选重置筛选动作）；禁止空白画布或报错坐标轴 | 空态与异常态走查 |

## 5. 实施步骤与推荐做法

1. 图表主题接入先于图表实现：注册 chrome 参数与序列色板，组件只引用。
2. 业务状态色先登记语义映射表，再落到图表与徽标。
3. 数据序列超过 7 类先评估分组/分面，再落色板。
4. 验收按 chrome 来源、语义映射、色板计数、数据量、Tooltip、空态六项走查，规则 ID 映射证据。

## 6. 禁止事项、失败及例外

禁止组件内写死图表轴色字色；禁止状态含义借序列色顺序表达；禁止高饱和撞色堆叠；禁止千点数据未聚合直渲染；禁止 Tooltip 输出未格式化长浮点或裸字段名；禁止空白画布冒充空态。BI 画布作品层色板为登记豁免域，不属违规。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：管理页趋势图的轴与文字色来自图表主题注册，告警等级色与页面徽标同一映射，趋势数据读预聚合资产，千点采样后渲染。

反例：图表组件内写死轴色导致主题切换失真；在线/离线状态直接取色板第 1、2 序列色；万点原始数据直渲染卡顿；Tooltip 输出 98.333333333% 这类未格式化浮点。

## 8. 验证、工具和交付验收

适用工具：repository、playwright、agent-system。图表走查证据入 .artifacts/agent-system/<task>/design-charting/。可判定验收：七条规则逐条有设计或执行证据；未执行的运行时验证标 NOT_RUN 并说明环境依赖。

Workflow：docs/workflows/ui-design.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 DRAFT · 来源 v1 CHT 条款与 VIX 残留子句迁移（环境绑定已剥离）。批准后生效；实质修改产生新 DRAFT 版本。关联：SPEC-DESIGN-TOKENS（令牌事实源）、SPEC-UI-VISUAL（页面视觉状态）、SPEC-DATA-WAREHOUSE-01/12/13（查询来源、筛选联动、编辑器债务）。
