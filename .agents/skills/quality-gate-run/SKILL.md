---
name: quality-gate-run
description: 按正式质量口径执行编译、lint、覆盖与适用扫描，输出命令/结果/耗时/失败证据。
---

# quality-gate-run

读docs/quality/DECISIONS.md、POM/scripts和工具registry。仅检查适用工具；业务改动按任务选择java-compile、lint-js、lint-css、java-verify并顺序执行；失败即停，定位修复后继续。

入口py -3 .agents/tools/run_task.py <当前有效任务包路径>；ADV-12-GATES.json是历史示例，须重建摘要和写域后再用。读取发现数、覆盖和SBOM。安全按D-02选择Snyk依赖或Trivy镜像，不重复PR门禁。输出命令/结果/耗时/失败/原始证据表；缺工具/授权=BLOCKED。不修改门槛和忽略来变绿，例外按质量决策及用户确认；不自动stash/Git。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。



