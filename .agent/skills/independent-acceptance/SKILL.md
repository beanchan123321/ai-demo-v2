---
name: independent-acceptance
description: 在交付复核时，由未参与该产物实现者读取实际文件、AC 和原始证据，独立判定通过、失败、阻塞或待复核。
---

# 独立验收

1. 读取 docs/references/task-contract.md、agents/runbooks/acceptance.md、任务包和适用批准规范。确认自己未参与被验产物实现；否则退回主控改派，不以更换角色名冒充独立。
2. 核 task_id、AC 输入/预期、实际输出文件、目标、工具版本、原始报告、退出码、发现/执行/失败/跳过数及输入 SHA256。直接打开文件与报告，不只读执行者总结。
3. 仅选择本任务必要的复验。Agent 设计改动用 py -3 .agent/tools/verify_agents.py；业务/API/UI 只在相应变更且前提就绪时运行手册命令。零测试、空 lint、--list、旧目标报告不能证明业务通过。
4. 对每项 AC 写 expected、actual、evidence、decision。需要而缺环境为 BLOCKED；行为不符为 FAIL；证据不完整或输入已变为 NEEDS_REVIEW；确不相关为 NOT_APPLICABLE 并给范围依据。
5. 发现问题交唯一实现写者修复后复验；验收者保持被验实现只读，只写任务允许的验收报告和原始证据。作者自测可以 PASS，独立复核未发生应明确记未执行，不能伪造独立通过。
6. 交主控逐项核验并整合。报告路径通常 docs/agents/acceptance/<task>.md；证据在 .artifacts/agent-system/<task>/<run>/acceptance/，先确认任务范围。

完成：必需 AC 均有当前证据、无未披露失败或阻塞，独立身份可追踪。配置与规范已批准生效不等于已完成所有角色运行实测。
