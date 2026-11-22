# 测试用例生成 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [test-generation.json](test-generation.json)。

## 触发条件

需求/缺陷缺少有效测试或覆盖证据。

## 输入与前置

REQ/AC、实际接口/页面/代码、数据和可用执行器。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 把REQ→AC→测试层级→数据→断言映射，识别高风险路径。
2. 检查当前Surefire/浏览器/API执行器，缺Failsafe不得假称IT已跑。
3. 生成必要正负/边界/权限/并发/失败恢复用例，避免镜像实现。
4. 实际运行并校验发现数、失败语义和报告目标。
5. 提交用例、首次失败/修复复验、未覆盖与下游回归包。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

AI Test主测试资产；Backend写所属单测；Requirements审AC，Acceptance独立复核。

可测AC→执行器/数据→测试资产→实际执行→复核。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

maven、Playwright、Newman、agent-system；性能另用已有JMeter。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：system-tests、health-regression、java-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

quality/<task>实际测试文件、src/test/java授权文件、docs/testing/<task>/{strategy,cases,regression}.md。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

断言可抓目标缺陷且有效发现/执行；没有测试发现或只--list不算通过。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

测试数据/实现缺失BLOCKED；合成mock只证明其测试层级，不报告集成通过。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


