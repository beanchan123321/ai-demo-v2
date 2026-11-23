# 功能开发 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [feature-development.json](feature-development.json)。

## 触发条件

新增业务能力或完整功能变更。

## 输入与前置

业务目标、已确认REQ/AC、现有实现、合同、相关Figma节点和授权范围。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. Main读项目和正式规范，生成最小任务图/共享上下文/写域锁。
2. Requirements定义状态、权限和AC并建/挂需求单（WQ4M52L8，父单=ADV-2）与需求迭代记录docs/requirements/iterations/<task>/iteration.md；Architecture/Design按影响提供合同和节点；关键变更先审。
3. 后端和前端只在依赖已满足且目录无冲突时实现最小代码与对应测试。
4. AI Test运行适用正反例/回归；验出bug按SPEC-TASK-MANAGEMENT-13建/挂缺陷单（AAHyEVgz）监管修复；Code Quality、安全和本地部署按风险检查。
5. Acceptance核真实文件与原始报告，Documentation同步有证据的最终变化，Main整合未完成。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Main按需选择Requirements、Architecture、Design、Backend、Frontend、AI Test、Code Quality、Security、DevOps、Documentation、Acceptance；无影响角色不启动。

REQ→合同/设计→实现→行为/质量检查→独立验收→文档；同目录串行。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、agent-system、maven；有UI才figma/npm/ESLint/Stylelint/Playwright；API用Newman；扫描/部署按前置选择既有工具。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：java-compile、java-verify、lint-js、lint-css、system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/requirements/<task>/、docs/requirements/iterations/<task>/iteration.md、docs/architecture/<task>/、docs/design/<task>/、授权源码/测试、docs/agents/acceptance/<task>.md。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

所有必需AC有对应实际行为和有效证据；正式变更获真实批准，无隐藏失败/阻塞。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

需求未决阻塞依赖；实现失败交owner复验；无Vue/DB等前提不假称功能完成。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


