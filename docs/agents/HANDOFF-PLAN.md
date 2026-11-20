# 任务交接标准与校验规划

状态APPROVED，目标契约v2。现有references/task-contract.md、agents/task-packet.schema.json和task_packet.py已经存在；本文件规定正式交接要求，现工具可实现的检查与待补能力分别说明。

## 包内容与示例

任务包必须写可观察goal、带输入/明确预期的AC、精确scope.write/forbidden、实际context文件、固定verify命令ID、注册workflow、standard ID/version/status、outputs、另一独立reviewer。新旧角色from/to映射需显式迁移；旧controller由兼容别名映射main_orchestrator；新任务使用正式ID，历史任务执行证据保持原始身份，不重写历史结果。

下面仅为候选的结构示例，文件路径均来自现有资产，未作为新任务执行；新增项须由主控核独立身份与写锁：

~~~json
{
  "schema_version": 2,
  "task_id": "ADV-12-HEALTH",
  "from": "main_orchestrator",
  "to": "ai_test_engineer",
  "goal": "健康检查必须拒绝404和DOWN，并接受真实健康200/UP",
  "acceptance": [
    {"id":"AC-HEALTH-1","input":"HTTP200，JSON status=UP","expected":"实际健康用例执行1项并退出0"},
    {"id":"AC-HEALTH-2","input":"404或status=DOWN","expected":"实际健康用例退出非0，外层回归确认预期失败"}
  ],
  "scope": {
    "write":["quality/playwright/tests/smoke.spec.js","quality/agent-system/health-regression.mjs","docs/testing/ADV-12-health.md"],
    "forbidden":["pom.xml","package.json",".codex/hooks/**","src/**","ops/**"]
  },
  "context":["AGENTS.md","agents/CONTRACT.md","docs/quality/DECISIONS.md","quality/playwright/playwright.config.js"],
  "verify":["health-regression","e2e-list"],
  "workflow":"bug-fixing",
  "standards":[{"id":"STD-TESTING","version":"1.0.0","status":"REVIEW"}],
  "draft_usage_reason":"仅在用户授权及既有正式规则范围使用待审验证方法，不代表规范获批准",
  "outputs":["quality/playwright/tests/smoke.spec.js","quality/agent-system/health-regression.mjs","docs/testing/ADV-12-health.md"],
  "independent_reviewer":"acceptance",
  "status":"READY"
}
~~~

## 依赖与共享上下文

当前schema未定义完整depends_on/目标/输入摘要/规范缺口扩展。规划阶段把它们写在docs/agents/<task>/context.md和ownership.md，通过context引用已存在文件；不要向现包塞任意未知字段并假称验证严密。下一阶段审核后再版本化schema并支持有向依赖、目标约束与严格additionalProperties。

## 实际调用方式

~~~powershell
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json
py -3 .agents/tools/task_packet.py agents/tasks/ADV-12-HEALTH.json agents/tasks/ADV-12-GATES.json --parallel
~~~

解析输出status、packets、errors及退出码。通过只证明实现已覆盖的结构/引用/冲突检查；当前不充分拒绝未知字段和错误类型、路径别名需加固。原目录禁止路径和角色边界仍由执行者实际核对。

## 交接完成条件

1. 发起者读到当前真实项目并给具体文件、前置、AC与工具；任务图无循环，目录锁无冲突。
2. 接收者校验任务包，核from/to身份、写域、标准版本、可用工具与所有context文件；不理解的业务成功条件退回主控。
3. 实现者交付范围内实际文件和原始结果，新增/修改分开列；证据有task/run、输入摘要、目标、发现/执行数和失败复验。
4. 下游读取文件、比对摘要、确认实际输出足以启动下一步；只收到文字“已完成”不确认接收。
5. 独立者复查必需AC，失败交回原写者；主控核原始证据后才能总判ACCEPTED。

## 状态映射

目标生命周期PLANNED→READY→RUNNING→VERIFYING→NEEDS_REVIEW→ACCEPTED。当前脚本还使用PASS等值；实施时显式迁移，不在同一包混用。命令PASS只反映该命令；PARTIAL/FAIL/BLOCKED/NOT_RUN不能变成任务完成。N/A要有范围依据；外部/工具前提缺失仍BLOCKED。

## 必须补的负例

非对象JSON、字段类型错误、未知字段、重复AC、越界输出、glob/..路径、大小写/链接别名、同目录并发、工具不属于接收者、失效标准版本、作者自验、依赖环均应可复现拒绝。runner还需拒绝absolute或//健康路径、目标覆盖/redirect离开loopback、Newman和Playwright目标不一致、旧输入hash及空测试。上述是后续实施验收条件，不声明当前实现已具备。

## 冲突与失败返回

返回错误路径/字段、实际与期望、受影响AC、可继续项与解除条件。重试保留首次错误和修正摘要；不要靠修改schema降低约束让旧包通过。权限/业务/架构需要决定的内容交主控；Git操作和生产动作不进入Agent任务包。



## 标准准入、独立身份和工具副作用补充

接收者不仅核版本，还核标准范围、状态、正文 SHA256、批准记录与本任务适用性；本批APPROVED依据和未来REVIEW候选分别列；摘要变化使旧评审和批准不再适用于新正文。

作者必须自测，不得作为自己交付物的唯一最终验收者；主控写过的产物也需要另一独立者复核。“作者自验”负例指唯一最终签收者等于作者，不是禁止作者运行自测。

现包 schema 没有 artifact_write/cache_write/external_effects 完整扩展。未来在 schema 迁移前，将源码/报告/target/cache/远端副作用写入 context/ownership 的现有引用文件；明确唯一写者与目录锁，不能因校验器忽略字段就认为获权。示例中的 draft_usage_reason/status 为目标设计说明，当前未知字段容忍属于待修缺陷；严格版本实施后按新 schema 再产生真实任务包。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

