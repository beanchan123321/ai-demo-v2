# 技术方案设计 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [architecture-design.json](architecture-design.json)。

## 触发条件

跨模块边界、数据/API/性能方案或技术决策需求。

## 输入与前置

REQ/AC、真实POM/配置/依赖、现有调用链和质量决策。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 画当前模块/依赖/数据流，指出架构测试和运行依赖真实状态。
2. 复用既有技术栈提出可比较方案和ADR，不为文档引入框架。
3. 定义API错误/幂等、数据库约束/迁移、事务和性能预算。
4. 列兼容、可靠性、安全、监控与回退影响。
5. 由相关实现者/测试审可执行性，架构/技术栈改变经Bean确认后交包。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Architecture主写，Backend/Frontend/AI Test/Security/DevOps按影响审，Main协调。

REQ→当前架构→候选/ADR→合同/数据/预算→审批→实现任务。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、maven、agent-system；数据/运行验证仅在实际前提就绪。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：java-compile、system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/architecture/<task>/{CURRENT,ADR,API,DATA,PERFORMANCE}.md。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

边界/契约/预算可验证，与根POM和正式决策一致；待选方案和已批准分开。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

无真实数据/目标不编性能数字；重大选型待批准而非直接实施。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


