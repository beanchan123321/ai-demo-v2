---
name: vue-feature-change
description: 按正式设计和任务包实现Vue页面组件、完整状态与响应式行为，并执行现有质量命令。
---

# vue-feature-change

读前端手册、任务包、实际package和适用Figma技能，核实目录/scripts、公共组件、请求层与Pinia；无页面/脚本记录缺口。

**黄金样板与共享壳强制约束**：新建或重构任何列表/管理页面前，必须先读取全站唯一黄金样板 `web/apps/kb/src/pages/KbSpaceManage.vue`（`/kb/bases`）与 `@web/shared` 导出清单（`AiPageShell`、`AiFilterBar`、`AiProTable`、`AiFormDrawer`、`AiFormDialog`、`PageHeader`、`AiTableActions`），严禁从零手写 `<el-card>` + `<el-table>` + `<el-pagination>` 样板结构；严禁硬编码色值、`:deep(.el-button|el-table|el-card)` 覆写及裸调 `ElMessage`/`ElNotification`。

实际实现组合API、显式类型、加载/空/失败/禁用态与响应式，复用Element Plus和token；规范缺失先DRAFT。运行lint-js/lint-css，脚本存在才运行typecheck/unit/build；真实页面操作和截图交独立复核。产物.artifacts，未经明确授权不得Git写入，禁止无关重构。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。



