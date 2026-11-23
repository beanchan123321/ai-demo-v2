---
topic: dw-figma-selfcheck-element-plus-traps
conclusion: Element Plus 固定列覆盖窄屏的解除方法与 5 页 Figma 自校度量工作流
source: ADV-110 会话（数据仓库五页面 Figma 自校）
last_verified: 2026-11-24
class: frontend
---

## 现状

数据仓库 5 页在 390×844 下页面级 scrollWidth 通过，但首列被「操作」固定右列覆盖；1920 下表格内宽 1590 vs 容器 1574 出现 16px 内部横向滚动。

## 根因

1. Element Plus 2.x 固定列 CSS 为 `.el-table__body-wrapper tr td.el-table-fixed-column--right{...position:sticky!important}`，scoped 样式里的 `position: static` 无 !important 时被整体覆盖；且 sticky right:0 在列宽(300px)大于滚动容器(268px)时被 containing block 钳制在行首，正好盖住首列。
2. 16px 内部溢出来自 shell `AdminLayout.vue` content padding 32px（Figma 为 24px），卡片 1608 vs Figma 1622，列宽合计 1590 按设计无错——跨域问题不能在页面侧修。

## 结论

- 解除固定列：`@media (width <= 900px){ .data-table :deep(.el-table-fixed-column--right){ position: static !important; } }`，操作列随表格横向滚动，首列恢复可见。
- 自校度量工作流：Playwright 登录（验证码 ABCD，勿 waitForURL）→ 遍历页面×视口采集 doc scrollWidth/按钮/表头/胶囊/分页 → 截图前把 `.el-scrollbar__wrap` scrollLeft 归零 → 1920+390 各一张存 artifacts。验证 sticky 是否解除要看 getComputedStyle(td).position，不能只看截图。
- dev server 端口冲突是常态：EADDRINUSE 报错可能来自重复启动，先用 netstat/Get-CimInstance 确认旧实例归属再复用或停掉；停进程前必须核对 CommandLine 归属。

## 复用条件

任何 Element Plus 表格页面做窄屏响应式或 Figma 自校时；同样适用于 el-table 其余 !important 覆盖点（如 el-icon 内联 size 需 `!important`）。shell padding 32→24 修正与 SeaTunnel mock 缺失、共享 StatusTag 999px 圆点样式偏差为跨域依赖，需 shell/mock 归属方处理或走规范提案。
