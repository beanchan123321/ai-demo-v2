# UI设计 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [ui-design.json](ui-design.json)。

## 触发条件

新增/修改信息架构、界面、组件或交互。

## 输入与前置

REQ/AC、官方Figma文件/实际节点、既有库、目标设备/内容。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 加载适用Figma技能，create_session，先search_design_system/get_libraries核复用。
2. 从信息架构到核心流程，构建可编辑组件/令牌与状态。
3. 定义空/加载/失败/权限/焦点/键盘/触控及恢复。
4. 按内容确定断点，核窄中宽/长文本/缩放/边界布局。
5. 回读实际节点截图，交代码映射/状态/资产；不可实现时走跨域提案。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Design主写Figma及设计说明，Frontend/AI Test/Acceptance审可落地/可测，Main协调。

REQ→库/节点→布局/状态→交互/响应式→回读/交接。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

figma MCP与其官方Skills、repository；已有实现才Playwright对照。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

官方Figma实际节点；docs/design/<task>/{information-architecture,states,handoff}.md。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

源可编辑、节点可查、状态完整、映射清楚；Figma权限未验证不记设计已完成。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

权限/额度/源不可用BLOCKED，保留本地规格，不新建替代官方文件。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


