---
name: agent-task-packet
description: 生成和校验v2任务包、具体写域、规范版本、注册命令与并行目录冲突。用于跨单元交接。
---

# agent-task-packet

读references/task-contract.md、agents/registry.json、agents/tools/registry.json和docs/standards/index.json。scope.write用具体相对文件，AC用{id,input,expected}，from/to不同；接收方有写权。

实际运行py -3 .agents/tools/task_packet.py agents/tasks/<task>.json；并行包加--parallel。命令用注册ID，规范状态/版本对应索引，草案写draft_usage_reason。outputs在scope内。参考真实ADV-12-HEALTH.json；校验失败修包再交接，附退出码。


## 共用执行边界

先使用 project-context-check 按当前任务固定输入与适用检查；规范跨域问题使用 standards-change-proposal。遵循 agents/CONTRACT.md 和 agents/tools/MANUAL.md。本批规范已由 Bean 明确批准并生效，核批准记录与内容摘要即可。纯 Agent 设计/文档任务只运行静态设计检查，不自动运行本技能中的业务构建、扫描或 UI 命令。作者必须自测，最终独立复核不能由作者唯一签发。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要，经 Hook 校验后执行本地 add/commit。本次 Bean 已批准该策略及本地提交，未授权 push/merge。机器拒绝时保留证据并处理具体原因，不绕过，也不重复索要已有授权。


