# 用户明确授权后的本地 Git 提交

状态：已由Bean应用。入口为[hooks.json](../../../.codex/hooks.json)及[policy_guard.mjs](../../../.codex/hooks/policy_guard.mjs)，授权逻辑为[git_authorization.mjs](../../../.agents/tools/git_authorization.mjs)。实际摘要见[安装记录](manifest.json)。

## 使用规则

用户明确授权本地提交后，主控直接推进，不重复确认。只确认本次提交的明确路径，排除用户既有改动、凭据和运行产物。不能从规划批准推定Git授权，不能从本地提交批准推定push/merge、删除或发布。

以下使用本会话真实用户原话；今后换成当次真实指令和当前文件清单，在仓库根目录单独执行：

~~~powershell
node .agents/tools/record_git_authorization.mjs --quote "git提交也你来完成" --quote "修改Hook，如果用户明确同意，就直接提交" --files-from .artifacts/agent-system/commit-files.json
git add -- agents/CONTRACT.md
git commit -m "Refactor Agent execution system" -- agents/CONTRACT.md
~~~

add/commit示例展示一个路径；实际需列出本次精确文件清单，不使用目录、通配符、-A、-a、amend或--no-verify。保留用户已有的其他暂存项。

## 机器检查

授权记录位于被忽略的.artifacts/agent-system/git-authorization.json，包含Bean真实用户原话、操作、仓库、可选会话、有效期和明确文件路径。守卫不再计算逐文件SHA、HEAD、索引blob或CRLF摘要，减少等待和token消耗；路径和授权仍必须匹配。

缺记录、过期、另一仓库、未授权路径、删除/重命名、空提交清单或Git读取失败均拒绝。会话ID为可选：记录时带 CODEX_THREAD_ID 则同会话校验，不带则跳过。只接受仓库根目录直接的字面Git命令；支持git -C指向同一根目录。支持&&或;串联的纯Git命令，每段独立通过完整授权校验（仓库、会话、有效期、精确路径）；管道、重定向、单&、嵌入脚本及混合非Git命令仍拒绝。add 与 commit 都必须列出 -- 后的精确文件路径；commit 仅接受 -m 说明加路径，amend、no-verify、-a 等参数不放行。push/merge及其他写操作不在当前机制支持范围；未来需要时按相应明确授权另行实现。GitHub远端写、密钥、生产发布、破坏性命令和Hook自身路径保护保持。

本地记录是会话指令转录，不是用户身份签名，不能阻止同等文件权限进程伪造。Hook不是任意脚本解释器或完整沙箱，Agent指令、任务权限和审查继续适用。审计写.artifacts/ai-agents/audit.jsonl，包含决策、授权ID、操作与会话，不写原始命令或凭据。

## 验证与维护

最小验证：`node --check .agents/tools/git_authorization.mjs`，再用一个已授权路径正例和一个未授权路径负例调用 Hook。无需每次运行完整 fixture 测试；高风险 Hook 修改才运行完整测试。

测试只覆盖授权正例、未授权路径负例和禁止操作清单；完整Hook协议在隔离fixture运行。真实Git提交结果另见Git历史与[交付报告](../DELIVERY.md)，模拟正例不代替真实提交。

旧Hook的HUMAN_ONLY规则拒绝直接补丁后，Bean手动执行[Apply-HookUpdate.ps1](Apply-HookUpdate.ps1)完成安装。脚本核摘要并备份至.artifacts/agent-system/hook-backup/，重复应用遇到内容变化即停止。候选文件保留为本次快照，不是第二份日常维护入口；以后维护正式Hook需重新核对用户授权和机器限制。
