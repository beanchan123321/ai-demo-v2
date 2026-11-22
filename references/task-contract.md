# Agent 任务包契约 v2

当前设计任务实例见 agents/tasks/ADV-12-DESIGN.json；前序真实业务样本见 agents/tasks/README.md，校验器 py -3 .agents/tools/task_packet.py <packet>；旧版字符串AC或命令串必须显式迁移，不自动猜测。

| 字段 | 约束 |
| --- | --- |
| execution_mode | QUICK / STANDARD / FULL；未填按 STANDARD；QUICK 可省略任务包与独立复核 |
| schema_version | 必须2 |
| task_id | ADV-key+可选任务后缀，或LOCAL-id；同批唯一 |
| from / to | agents/registry.json 的单元/模式，不得相同 |
| goal | 可观察结果 |
| acceptance | 非空{id,input,expected}，ID唯一 |
| scope.write | 具体相对文件，不接受glob/绝对路径/../反斜杠/保护文件；落在to写域 |
| scope.forbidden | 明确禁止路径；与write不能冲突 |
| context | 非空且实际存在的本地必读文件 |
| verify | 非空注册command ID；属于接收单元可用工具 |
| jira_id | 建议字段：本任务对应的ONES ADV工单key（如ADV-14）；先查重再建单，父单=对应单元大型工作且关系真实存在；省略时在交付说明记录原因 |
| workflow | docs/workflows/index.json已注册ID |
| standards | 当前索引中的id/version/status |
| draft_usage_reason | 引用未批准标准时必填，说明实际适用正式规则 |
| outputs | 非空，均在scope.write，交付时必须存在 |
| independent_reviewer | FULL 必填另一注册单元或模式；QUICK / STANDARD 可省略，报告需说明未独立复核 |
| status | READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW |

同目录并行写入由 --parallel 校验拒绝。任务包只缩小权限，不授权改保护文件；依赖/架构/正式标准变化另需用户批准。任务输出与状态写结果文件，原始证据写.artifacts。示例为真实健康检查修复，不虚构业务API或不存在ADR。


批准准入：FULL 接包才读取catalog/index的approval并核内容摘要；QUICK / STANDARD 只读取实际相关规范和项目约束。task_packet.py 校验写域、命令、状态和模式；不要为了轻量任务生成完整证据链。未知字段/复杂类型的严格防御仍列未完成项，扩展信息放配套context，不能据此放宽限制。

同一个人换角色名不形成独立复核；作者自测与外部/另一实例独立复核分别报告。当前设计配置批准即时生效，不需要为了加载启动所有Agent；已运行实例不声称热加载。

