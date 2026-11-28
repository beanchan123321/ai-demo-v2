> **[DEPRECATED 2026-11-27]**：已彻底清除 ONES，项目已改回 Jira（`ADV`，`https://beanchan123321.atlassian.net`）做项目管理/需求管理，Notion（`ai-demo-v2`，`41ec164a-7ba0-81eb-b830-f120b2292ea5`）做文档管理。

---
topic: ones-figma-full-connection
conclusion: Bean 2026-11-23 定调「每个流程都和ONES打通、有工作就有任务、需求单+迭代记录、bug入ONES监管、全员可读ONES和Figma」；落地为TM-12/TM-13两条规则+契约1.1锚点+13单元TOML/runbook同步+三Workflow注入
source: Bean 会话（ONES需求单ADV-91 / 执行任务ADV-92，LOCAL-20261123-ONES-FIGMA 兜底号）
last_verified: 2026-11-23
class: governance
---

# ONES/Figma 全连接口径（TM-12/TM-13）

## 现状

TM-10/11 已覆盖「开工建单+归口路由」，但三类缺口：需求变更无需求单与迭代记录要求、bug 无缺陷单监管要求、Figma 仅 3 单元注册。

## 根因

此前 ONES-first 规则只管「任务追踪」维度，没有把「需求」「缺陷」两条业务流纳入；工具注册表按角色职能分配 figma，未按 Bean 的「全员读」指令放开。

## 结论

- SPEC-TASK-MANAGEMENT-12：需求类变更建/挂需求单（WQ4M52L8，父单=ADV-2）+ 维护 docs/requirements/iterations/<task>/iteration.md，迭代记录与需求单 key 互相引用。
- SPEC-TASK-MANAGEMENT-13：验出 bug 建/挂缺陷单（AAHyEVgz，受托人=修复归属单元，父单=对应单元大型工作），状态流转「修复中→待回归→完成」，复验通过才流转完成。
- figma 进入全部 13 单元工具清单（读取全员，编辑仍限 Design/Frontend）；契约 3.4.0 新增 1.1 全流程 ONES/Figma 连接锚点。

## 复用条件

任何涉及需求变更、bug 流转或新单元接入的任务，先查本口径与 SPEC-TASK-MANAGEMENT 1.5.0；真实落单为 ADV-91（需求，父单 ADV-2）与 ADV-92（任务，父单 ADV-1）。
