# Agent 编排去硬编码：配置与提示词的分工（ADV-193）

> 一句话结论：问句能力路由、动作词映射、空结果口径、主管层工具边界属于**部署配置**；「该委派给谁、参数怎么写、失败怎么答」属于**Agent 提示词**；代码只保留引擎协议与通用语法启发式。

## 三类内容的归属

| 内容 | 归属 | 载体 |
| --- | --- | --- |
| 能力 → 承接专家（字段解释/人员访问…） | 部署配置 | `ai-agent.capability-routes` |
| 动作词 → 访问路径 + 空结果口径 + 披露文案 | 部署配置 | `ai-agent.action-uri-tokens`（`fallback-when-empty` / `disclosure`） |
| 主管层禁止直接调用的工具 | 部署配置 | `ai-agent.supervisor-blocked-tools` |
| 承接 Agent 编码（数仓/账号/可直连 dispatch 的专家） | 部署配置 | `ai-agent.dataset-specialist-code` / `user-access-specialist-code` / `ontology-dispatch-specialist-codes` |
| 模型可见反馈文案（熔断/越权/参数校验） | 部署配置（模板） | `ai-agent.feedback.*`，代码只填 `{tool}`/`{times}` 等事实 |
| 委派规则、字段解释优先级、失败口径、时间解析、校验信号响应 | Agent 提示词 | `ai_agent.system_prompt`（Flyway V20/V22/V23/V24） |
| ReAct JSON 协议、工具白名单校验、时间边界换算 | 代码 | `AgentOrchestratorService` |
| 中文问句形状词表、字段名语义正则 | 代码（通用启发式，跨业务复用） | `DatasetQuestionParser` |

## 关键教训

1. 同一份规则同时写在 Java 字符串和提示词里，必然漂移；模型看到的提示词才是行为事实源。
2. 编排层注入子专家上下文时，只注入 `[系统事实]`（数据集清单、预匹配结果、认知卡片），不要注入「禁止向用户索要 datasetId」这类行为指令。
3. 空结果回退必须由配置显式开启，且结论要 authoritative 透传，否则主管会把「有访问记录」改写成「登录过系统」。
4. 数据质量兜底按值形态判断（IP/纯 ID 不是模块名），按访问路径归并模块，比按业务词判断更稳。
5. 枚举值不存在与字段不存在是两种口径：前者要给出可选值，后者才列可用字段。

6. 「系统纠正」不应该由代码写作文：代码只发 `[校验未通过]` / `[工具上限]` 机器标记，怎么改写在提示词里。
7. 代码里出现承接 Agent 编码（`dw-data-specialist` 等）就是硬编码，必须走配置；用「改配置后行为随之变化」的用例锁死这一点。

## 仍待处理

- 人员/路径/模块字段识别仍以列名与中文名正则为主，应优先读取数据集声明的字段语义；
- `extractUsernameFromTask` 仍依赖中文触发词与用户名正则；
- `DatasetQuestionParser` 的中文意图词表仍是代码常量（跨业务通用，暂不迁）；
- 面向用户的确定性回答文案属产品文案，尚未抽消息目录。

## 验证基线（2026-12-05）

- 单测：ai-agent-service 106、ontology-service 12、data-warehouse 363 全通过。
- V24 迁移后复验：12月3日异常 8 条；12-04 登录口径 bean2 1159 次访问 + 8 个模块 + 披露；上周 25 条；本周按天 42 条；PATCH 非法枚举仍正确列出可选值。
- 工作台 SSE：「异常日志有哪些字段」1 步 119ms；「2026-12-04 有多少人登录过系统…」返回 bean2 + monitor/admin 等模块 + 口径说明；「上周有多少异常数据」25 条与 Doris 直查一致。

## 收口记录（2026-12-05）

- 提交 `8ec1eed`（rebase 到 origin/main 后推送），33 个文件，+6818/-241。
- Jira `ADV-193` 已流转「完成」，证据评论 commentId `10105`。
- GitNexus `detect-changes` 报 critical（27 个变更符号 / 1224 条受影响流程）。逐符号 `context()` 复核结论：真实代码符号的调用面收敛在各自模块的 HTTP 入口与单测，无跨服务符号依赖；1224 条里绝大多数是 `docs/architecture/...` 的 Markdown Section 节点被挂进全图流程造成的误报。后续遇到同类 critical 应先分辨「文档节点误报」与「真实符号扩散」。
- `agents/tasks/.active-task.json` 已置为 `IDLE` 并记录 `closed_task_key`，避免历史授权被当成仍有效。

## 治理工具缺口（待提案）

`task_packet.py` 的 `STATES` 有 PASS/BLOCKED 等终态，但 `requires_phase0` 的业务任务包一旦不是 READY/RUNNING 就报错，等于**没有「已关闭的业务任务包」合法表示**。当前做法：包状态置 `PASS` + `phase0.status=DONE` + `closure` 证据块，接受校验器报 7 条「包仍须处于进行中」类错误，并在 `closure.note` 写明。若要彻底解决，需要给 schema 增加终态分支（或把已关闭包移入 `agents/tasks/archive/`），属规范变更，须走 `standards-change-proposal`。
