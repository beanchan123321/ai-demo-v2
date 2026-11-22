# 代码审查 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [code-review.json](code-review.json)。

## 触发条件

有需要审查的改动集、缺陷修复或质量问题。

## 输入与前置

完整diff、上下文/调用链、REQ/AC、适用规范和原始报告。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 确认作者/评审者不同，读取完整diff与受影响上下文。
2. 运行实际可用lint/Maven等，记录范围和发现数。
3. 定位可触发问题与影响/文件/行，P0-P3分级、区分基线与新增。
4. Sonar可用时等待后台与最终Gate，不只看上传成功；误报提案统一审核。
5. 向owner发精确修复包，读取新diff并同条件复查，未解项保留。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Code Quality源码只读；实现owner修复；Main/Acceptance整合独立复核。

diff/规范→检查→发现→owner修复→独立复查。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、ESLint、Stylelint、maven、agent-system、已有Sonar能力。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：lint-js、lint-css、system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/reviews/<task>/{review.md,findings.json,recheck.md}。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

每条发现有复现依据；必需门禁无未披露失败；源码未被评审者越权修改。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

受保护Hook错误交用户手工处理；无Sonar不可称通过Sonar。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


