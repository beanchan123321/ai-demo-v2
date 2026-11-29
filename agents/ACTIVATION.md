# 生效、使用与回退

状态 APPROVED。Bean 已明确批准本批设计、配置、Skills、Workflow 与全部规范，当前即按正式契约执行，无需再次确认。批准来源和最终内容摘要见 [批准记录](../docs/agents/approvals/ADV-12-approved.json)。

1. ADV-153起双端禁用子Agent实例，13份TOML/MD配置已删除；13个执行单元降级为主会话按 SPEC-ROUTING-MATRIX 归属后切换的角色指令库，唯一执行依据为 agents/runbooks/<unit>.md。角色、写域、工具、Skills和Workflow由 registry.json 关联。
2. 现有运行实例不能声称热加载；下一次实例化读取新TOML。当前主控直接遵循已批准契约和手册，不以重启或全角色测试拖延本地规则生效。
3. 设计文件检查运行 py -3 .agent/tools/verify_agents.py，仅解析/核对本地文件并写 .artifacts/agent-system/design-validation.json，不运行服务、业务测试、扫描或全量工具探测。
4. 未来实际任务先按QUICK / STANDARD / FULL选择最小流程：QUICK不强制任务包和独立复核，STANDARD保留项目检查与针对性验证，FULL才强制完整任务包、独立验收和完整证据。当前会话允许委派时才调度。
5. 需要回退时比对已保存版本和批准摘要，按用户授权修改对应文件并记录原因；不删除资产、不自动恢复他人未提交改动。

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。Hook 机制已于 2026-11-22 按 Bean 指示移除（docs/agents/hook-update/README.md 为历史记录），实际提交以 Git 结果为准。


