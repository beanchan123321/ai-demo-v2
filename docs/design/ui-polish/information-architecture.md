# UI 收口 · 信息架构（ADV-122）

任务：StatusTag 对齐 Figma、首页驾驶舱缩略图数据驱动、内容区 padding 统一。
设计源：Figma `HMQcM06vmEIs2vjctF2Hjo`（本任务仅读，未写设计）。

> 2026-12-05 更新：全站应用/页面/导航/组件/令牌现状见 [B11-1-site-audit-20261205.md](B11-1-site-audit-20261205.md)（ADV-218），本文保留为 ADV-122 的历史设计口径。

## 1. 服务能力

产出归属企业智能中枢的「数据分析 + 智能监控 + 数据治理」入口壳层一致性：统一状态语义胶囊、首页驾驶舱入口的真实指标表达、跨微应用一致的内容区内边距。不新增业务功能。

## 2. 页面结构（导航路径）

- 首页 `/home`（shell，AdminLayout）→ 我的驾驶舱（210×112 缩略图网格，点击进入 `/bi/dashboard`）+ 当前用户信息卡。
- 系统管理 `/system/*`（47:2 系列）：Main Content 1672 宽，内容容器 x=32, y=24（水平 32 / 顶 24）。
- 日志管理 `/log/*`（57:2 系列）：同系统骨架（水平 32），状态胶囊为 20 高紧凑变体（57:367）。
- 数据仓库 `/warehouse/*`（60:2 系列）：内容容器 x=24, y=24（水平 24 / 顶 24）。
- 驾驶舱 `/bi/dashboard`（43:2）与监控 `/monitor/*`（65:2 等）：本次未取证 Figma padding，保持 shell 默认 32（遗留项）。

## 3. 关键组件与数据流

- StatusTag（shared）：纯展示胶囊，props = value/label/tone/size/map；size="sm" 对应 20px 变体。
- Home 缩略图：`GET /api/overview` → `kpis[]`（users/panels/datasets/alerts）→ SVG 迷你柱（log 归一化）+ 趋势折线 + aria-label 摘要；容器保持 Figma 35:136 的 210×112。

## 4. 状态矩阵

见 states.md（尺寸变体/空态/异常态）。

## 5. 断点

- ≥1101px：shell 默认布局。
- ≤900px：侧栏折叠、content padding 16px、表格随容器滚动；验证 390×844 无横向溢出。
