---
name: security-scan-triage
description: 在明确授权范围实际检查安全、去重分级和复验，报告工具限制与未覆盖。
---

# security-scan-triage

读安全手册与D-02，probe扫描器、规则、镜像、凭据和漏洞库；缺失=BLOCKED，不自动安装/外扫。

按docs/references/commands.md实际调用Gitleaks密钥、Semgrep代码、Snyk依赖high、Trivy镜像CRITICAL/HIGH ignore-unfixed；检查认证/对象权限/注入/上传/日志。

记录规则、位置、可利用性、影响和脱敏证据，P0-P3定级。业务修复交开发再同范围复扫，报告原始命令/退出码/耗时/误报依据/缺口。禁止凭据原文、降门槛、未授权Git写入和生产操作。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。



