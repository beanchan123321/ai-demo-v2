# Agent 任务包契约 v2

当前设计任务实例见 agents/tasks/ADV-12-DESIGN.json；前序真实业务样本见 agents/tasks/README.md，校验器 py -3 .agents/tools/task_packet.py <packet>；旧版字符串AC或命令串必须显式迁移，不自动猜测。

| 字段 | 约束 |
| --- | --- |
| schema_version | 必须2 |
| task_id | ADV-key+可选任务后缀，或LOCAL-id；同批唯一 |
| from / to | agents/registry.json 的单元/模式，不得相同 |
| goal | 可观察结果 |
| acceptance | 非空{id,input,expected}，ID唯一 |
| scope.write | 具体相对文件，不接受glob/绝对路径/../反斜杠/保护文件；落在to写域 |
| scope.forbidden | 明确禁止路径；与write不能冲突 |
| context | 非空且实际存在的本地必读文件 |
| verify | 非空注册command ID；属于接收单元可用工具 |
| workflow | docs/workflows/index.json已注册ID |
| standards | 当前索引中的id/version/status |
| draft_usage_reason | 引用未批准标准时必填，说明实际适用正式规则 |
| outputs | 非空，均在scope.write，交付时必须存在 |
| independent_reviewer | 另一注册单元或模式；作者必须自测，但不得作为自己产物的唯一最终验收者 |
| status | READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW |

同目录并行写入由 --parallel 校验拒绝。任务包只缩小权限，不授权改保护文件；依赖/架构/正式标准变化另需用户批准。任务输出与状态写结果文件，原始证据写.artifacts。示例为真实健康检查修复，不虚构业务API或不存在ADR。


批准准入：接包读取catalog/index的approval，核正文SHA256与docs/agents/approvals/ADV-12-approved.json绑定内容。当前task_packet.py负责v2字段/写域/命令/状态，完整批准摘要由verify_agents.py检查；不能把轻量包校验当全文规则验收。未知字段/复杂类型的严格防御仍列未完成项，扩展信息放配套context，不能据此放宽限制。

同一个人换角色名不形成独立复核；作者自测与外部/另一实例独立复核分别报告。当前设计配置批准即时生效，不需要为了加载启动所有Agent；已运行实例不声称热加载。

