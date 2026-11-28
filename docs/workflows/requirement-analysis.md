# 需求分析 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [requirement-analysis.json](requirement-analysis.json)。

## 触发条件

目标含糊、业务流程/权限/状态待定义。

## 输入与前置

用户目标、现有功能、角色资源、约束和关键未知。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. Jira / Notion需求单先行：需求类变更先建/挂需求单（WQ4M52L8，父单=ADV-2，受托人显式）并开始维护需求迭代记录；再检查真实项目已有能力和相关历史，不重写现有功能。
2. 拆目标、范围、角色动作对象/租户、字段和状态转换。
3. 覆盖异常、重复、并发、超时、取消、补偿及NFR。
4. 写独立故事和输入/操作/可判定预期AC，列业务待决。
5. 向方案/设计/测试交接并核收到同版本，重大业务决定交Bean。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Requirements主写，Main协调；Architecture/Design/AI Test审可实现/可测。

事实→范围→状态/权限→故事/AC→可测审阅。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、ones、agent-system，复用任务包Skill。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agent/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/requirements/<task>/{requirements,process,stories,acceptance}.md、docs/requirements/iterations/<task>/iteration.md（需求迭代记录，与Jira / Notion需求单key互相引用）。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

每条REQ有可测AC和归属，关键未知显式，未编造业务决策。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

未知成功定义/角色归属阻塞相关故事；继续明确部分。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


