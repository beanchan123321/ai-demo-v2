---
name: vue-feature-change
description: 按正式设计和任务包实现Vue页面组件、完整状态与响应式行为，并执行现有质量命令。
---

# vue-feature-change

读前端手册、任务包、实际package和适用Figma技能，核实目录/scripts、公共组件、请求层与Pinia；无页面/脚本记录缺口。

实际实现组合API、显式类型、加载/空/失败/禁用态与响应式，复用Element Plus和token；规范缺失先DRAFT。运行lint-js/lint-css，脚本存在才运行typecheck/unit/build；真实页面操作和截图交独立复核。产物.artifacts，未经明确授权不得Git写入，禁止无关重构。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要，经 Hook 校验后执行本地 add/commit。本次 Bean 已批准该策略及本地提交，未授权 push/merge。机器拒绝时保留证据并处理具体原因，不绕过，也不重复索要已有授权。



