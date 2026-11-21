# 任务上下文：企业级 UI/UX 设计标准缺口收编（V1 参考）

- goal：补齐 v2 设计标准体系相对企业级 Design System 完整清单的缺口，把 V1 已验证的设计规范吸收为 v2 DRAFT 提案；形式为规范文档（绑定 ui_ux_designer 执行），不另建平行文档体系。
- 任务：ADV-12 延续；提案走 docs/agents/STANDARDS-CHANGE.md 统一流程，提案轮次初始全部为 DRAFT；2026-11-21 经 Bean 会话批准后转正生效（见未决点更新与批准记录）。
- 用户口径：Bean 2026-11-21 明确「需要建立，然后看是成为文档还是绑定给agent」「设计规范，也可以参考V1的」；基于仓库现状判断为绑定现有 Agent 规范体系。
- AC：
  1. 对照企业级设计标准 14 项清单与 v2 现有 17 领域 59 细则，给出覆盖判定与缺口清单；
  2. 真实缺口（页面布局模式、数据表格、无障碍底线）按 SC-001 先例格式落盘 3 份 DRAFT 提案，含九项完整候选正文；
  3. 已覆盖项不重复立项，无障碍提案只含真增量并显式引用既有权威规则；
  4. V1 源材料剥离环境绑定（.tm-page/filter-bar 具体类名、v1 文件路径、v1 表名），保留可迁移工程规则与用户拍板记录；
  5. py -3 .agents/tools/verify_agents.py 通过。
- 输入摘要：V1 docs/02-design/PAGE_PATTERNS.md（PGP v1.2，6 条强制）、TABLE_DESIGN.md（TBL v1.1，7 条强制）、03-interaction/ACCESSIBILITY.md（A11Y v1.0，6 条底线）；V1 均为只读仓库。
- 关键约束：v2 已批准规范不得直接修改；同规则只保留一个权威来源（去重红线）；V1 只读；本轮不建新 Figma 文件、不改 Agent 配置。
- 写者：main_orchestrator（写域 docs/agents/**）。目标环境：本仓库文档资产，不涉业务代码。
- 未决点：V1 CHART_DESIGN（图表设计）与 BUTTON_GUIDELINES（按钮）按 absorption README 口径待本批消化后按需提出。3 份提案已由 Bean 2026-11-21 会话内确认领域 owner 复核通过并批准生效（批准记录 ADV-12-APPROVAL-20261121-DSG，并入 docs/agents/approvals/ADV-12-approved.json），正文落盘 docs/standards/ui-ux/page-patterns.md、table.md、accessibility.md，catalog/index/registry/总则同步。
- 本轮适用验证：py -3 .agents/tools/verify_agents.py 实际结果 1072 项检查 25 项失败；失败项全部为本任务之外的并行改动触发（本回合期间 registry.json/catalog.json/index.json/plans 等被并行集成进程修改并新增 data_engineer 配置，批准摘要与数量断言失效；失败清单无一项指向 docs/agents/design-system-gap/），本目录 4 个新增文件自身通过静态校验范围；无业务实现改动，不运行 Maven/服务/浏览器/扫描/部署。

## 覆盖判定（企业级设计标准 14 项清单 vs v2 现有体系）

| 清单项 | v2 现有覆盖 | 判定 |
| --- | --- | --- |
| 01 产品设计规范 | SPEC-PRODUCT-REQUIREMENTS/BUSINESS-PROCESS/USER-STORIES/ACCEPTANCE-CRITERIA | 已覆盖 |
| 02 信息架构规范 | SPEC-UX-DESIGN（主路径/导航/术语/当前位置） | 已覆盖 |
| 03 UI 视觉设计规范 | SPEC-UI-VISUAL（8 条） | 已覆盖 |
| 04 Design Tokens 规范 | SPEC-DESIGN-TOKENS（8 条） | 已覆盖 |
| 05 基础组件库规范 | SPEC-COMPONENT-LIBRARY（8 条） | 已覆盖 |
| 06 业务组件库规范 | SPEC-COMPONENT-LIBRARY（基础/业务分层）+ SPEC-FRONTEND-COMPONENTS | 已覆盖 |
| 07 页面布局规范 | 无对应细则（缺页面结构选型/页头/筛选区/工具栏/双栏页规则） | 缺口 → SC-005 |
| 08 交互设计规范 | SPEC-INTERACTION-DESIGN + SPEC-INTERACTION-STATE-FEEDBACK（待批准） | 已覆盖 |
| 09 数据表格规范 | 无对应细则（操作列/列宽对齐/空值/分页/批量条全空缺） | 缺口 → SC-006 |
| 10 响应式设计规范 | SPEC-RESPONSIVE-DESIGN（8 条断点/触控/缩放） | 已覆盖 |
| 11 无障碍与可用性规范 | 部分覆盖：对比度/双编码/图标/焦点恢复/触控目标已有权威规则；缺页面层键盘主流程、文案直白、聚合验收清单 | 缺口（窄） → SC-007 |
| 12 设计交付与验收规范 | SPEC-FIGMA-DELIVERY + SPEC-UI-ACCEPTANCE + SPEC-VISUAL-CONSISTENCY | 已覆盖 |
| 13 Vue 组件映射规范 | SPEC-FIGMA-DELIVERY-07（节点→组件→令牌映射） | 已覆盖 |
| 14 设计版本与变更管理规范 | docs/standards/LIFECYCLE.md + STANDARDS-CHANGE.md | 已覆盖 |

结论：14 项中 10 项已覆盖，真实缺口为 07 页面布局、09 数据表格、11 无障碍（窄缺口）；V1 的 PGP/TBL/A11Y 三份文档正好一一对应，作为提案源材料。
