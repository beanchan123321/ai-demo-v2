---
name: java-spring-change
description: 在现有多模块Java/Spring/MyBatis微服务工程实际实现、补行为测试、编译并验证。
---

# java-spring-change

读统一契约、后端手册、任务包、相关代码测试、POM和正式质量决策；核对JDK/Maven。

复用原生MyBatis，只改任务文件；不擅自改栈/依赖/规范。为行为变化补必要正常与失败断言；低影响文档改动不机械加测试。运行java-compile/java-verify，使用仓库settings；检查Surefire发现数、JaCoCo/SBOM。失败定位修复后重跑，不降门禁。按result.json交文件、原始日志和未覆盖项，独立验收，未经明确授权不得Git写入或发布。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。



