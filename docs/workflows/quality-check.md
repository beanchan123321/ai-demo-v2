# 质量检查 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [quality-check.json](quality-check.json)。

## 触发条件

阶段交付、修复后复验、质量汇总。

## 输入与前置

任务包、实际变更、正式门禁与工具前提。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 先核D-01/D-02/1%覆盖门槛及当前工具，不重复增门禁。
2. 运行适用构建/单测/lint/行为/安全/镜像等，保留每项原始结果。
3. 核发现数、skip、SBOM/覆盖率及报告输入hash，定位基线失败。
4. 失败交唯一owner修复再复验，不能通过工具fallback降标准。
5. 独立者逐AC核证据，Main分run_status/task_status交付。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Main按影响选择Code Quality、AI Test、Security、DevOps，Acceptance核汇总。

范围/正式门禁→工具/环境→实际结果→修复→独立核验。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

现有quality-gate-run及按需工具；Sonar最终Gate待补。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：java-compile、lint-js、lint-css、java-verify、system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

.artifacts/agent-system/<task>/<run>/、docs/agents/<task>/quality.md与未完成清单。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

必需项全部有有效结果，无FAIL/BLOCKED被总PASS掩盖。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

空lint/跳过扫描/旧hash均不证明完成；当前Hook lint失败仍保留FAIL。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


