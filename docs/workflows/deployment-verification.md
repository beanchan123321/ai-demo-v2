# 部署验证 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [deployment-verification.json](deployment-verification.json)。

## 触发条件

构建/运行/配置/监控或本地部署验收。

## 输入与前置

真实jar/镜像、目标环境与端口、配置、预算和回退方案。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 核JDK/CLI/daemon/端口/资源/配置/目标，禁止读出真凭据。
2. 按根POM构建并记录jar/镜像digest；Dockerfile差距先提出方案。
3. 只在授权本地/测试启动任务拥有的进程，等待ready/health而非仅进程存在。
4. 检查真实指标、日志、抓取/告警与必要故障恢复；缺promtool/Compose列前提。
5. 保存启动/停止及回退证据，关闭仅本任务资源，交独立复核。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

DevOps主运行；Security查镜像；AI Test/Acceptance核行为，Main协调。

构建/配置→工具/端口→启动→健康/指标→故障/停止→独立验收。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

maven、JAVA_HOME/java、Docker、promtool、Playwright/Newman；不用K8s新演进。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：java-verify、health-smoke、api-smoke、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/deployment/<task>/{preflight,runbook,rollback}.md及本地运行报告。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

构建/启动/ready/实际接口/停止有证据，回退边界清楚；生产发布仍不在任务范围。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

daemon/配置/监控缺失BLOCKED；不删卷/旧镜像/他人进程来清环境。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


