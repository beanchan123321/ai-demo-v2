# 指令、任务契约与机器执行边界

正式执行依据为 AGENTS.md、agents/CONTRACT.md、角色手册、任务包及已批准规范。有效写域取交集；相同目录串行，任务包不扩大授权。

Bean已明确授权修改Hook，并要求用户同意后直接提交。本地add/commit已批准，push/merge未授权。授权机制由.agents/tools/git_authorization.mjs检查真实用户原话的本地记录、仓库、会话、HEAD、有效期、精确文件和内容摘要；记录不是身份签名。

实际安装状态见docs/agents/hook-update/manifest.json。原Hook的HUMAN_ONLY规则曾对.codex/hooks/及.codex/hooks.json修改返回拒绝；Agent未切换写工具绕过。Bean已手动应用更新，实际文件摘要与通过测试的候选一致；2026-11-21起授权add/commit支持&&或;串联的纯Git命令并逐段校验授权。新策略恢复GitHub写拦截并保留自保护；管道、重定向、嵌入脚本及混合非Git命令仍拒绝。

Hook matcher、工具执行入口与角色身份并非完整隔离沙箱；Python任务包和固定argv校验提供治理检查，不能声称阻止所有可能写操作。未覆盖路径/目标/证据失效问题记录在未完成清单，禁止用更换工具规避拒绝。

Agent设计使用纯静态verify_agents.py；本次追加Hook变更运行针对性Node测试和限定文件ESLint，不运行Maven、业务服务、UI、全量扫描或部署。运行器只在实际任务需要且前提满足时使用。

