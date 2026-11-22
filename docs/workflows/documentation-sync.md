# 文档同步 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [documentation-sync.json](documentation-sync.json)。

## 触发条件

实现/规范/架构/部署变化需文档同步。

## 输入与前置

最终真实diff/验证、批准来源、现有文档和官方Notion页面。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 对照源码/脚本/配置/规范清单和原始证据，定位漂移。
2. 最小更新本地文档，说明实际能力、未完成和版本。
3. 核文档链接/命令/目录，保留历史和正式批准来源。
4. 授权同步时先fetch官方Notion及语法规范，按唯一old_str最小更新，不建第二项目。
5. 记录warnings/异步结果/真实URL和待同步清单，领域复核后交主控。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Documentation主写；领域拥有者审事实，Main协调官方入口。

最终事实/批准→本地文档→一致性检查→授权同步→核结果。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、agent-system、Notion MCP，复用knowledge-capture Skill。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

README/docs/guides/docs/changelog/docs/notes和既有Notion授权页面。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

文档与当前事实一致、链接有效、未假称同步/批准/能力通过。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

外部权限/冲突保留本地待同步；不整页覆盖未知子内容。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


