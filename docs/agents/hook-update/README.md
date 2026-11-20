# 用户明确授权后的本地 Git 提交

状态：已由Bean应用。入口为[hooks.json](../../../.codex/hooks.json)及[policy_guard.mjs](../../../.codex/hooks/policy_guard.mjs)，授权逻辑为[git_authorization.mjs](../../../.agents/tools/git_authorization.mjs)。实际摘要见[安装记录](manifest.json)。

## 使用规则

用户明确授权本地提交后，主控直接推进，不重复确认。核对已有暂存区和未提交改动归属，把本次确切文件路径写入JSON字符串数组，排除凭据、运行产物、他人文件及未授权业务改动。不能从规划批准推定Git授权，不能从本地提交批准推定push/merge、删除或发布。

以下使用本会话真实用户原话；今后换成当次真实指令和当前文件清单，在仓库根目录单独执行：

~~~powershell
node .agents/tools/record_git_authorization.mjs --quote "git提交也你来完成" --quote "修改Hook，如果用户明确同意，就直接提交" --files-from .artifacts/agent-system/commit-files.json
git add -- agents/CONTRACT.md
git commit -m "Refactor Agent execution system" -- agents/CONTRACT.md
~~~

add/commit示例展示一个路径；实际需列出本次精确文件清单，不使用目录、通配符、-A、-a、amend或--no-verify。提交前读取git diff --cached --stat及具体差异。commit显式文件清单只提交这些已暂存且批准的文件，保留用户已有的其他暂存项；不写路径时要求整个暂存区均获本次批准。

## 机器检查

授权记录位于被忽略的.artifacts/agent-system/git-authorization.json，必须APPROVED并包含Bean真实用户原话、仓库、当前会话ID、当前HEAD、记录时间、有效期和每个文件SHA256。记录器默认有效期1小时，守卫接受最长24小时。摘要采用UTF-8文本CRLF转LF，兼容Windows暂存行尾归一化；工作区和暂存区内容都必须匹配。提交改变HEAD后旧记录失效。

缺记录、过期、另一会话/仓库/HEAD、内容变化、未授权路径、删除/重命名、空暂存或Git读取失败均拒绝。只接受仓库根目录直接、单独的字面Git命令；支持git -C指向同一根目录。push/merge及其他写操作不在当前机制支持范围；未来需要时按相应明确授权另行实现。GitHub远端写、密钥、生产发布、破坏性命令和Hook自身路径保护保持。

本地记录是会话指令转录，不是用户身份签名，不能阻止同等文件权限进程伪造。Hook不是任意脚本解释器或完整沙箱，Agent指令、任务权限和审查继续适用。审计写.artifacts/ai-agents/audit.jsonl，包含决策、授权ID、操作与会话，不写原始命令或凭据。

## 验证与维护

~~~powershell
node --test .agents/tools/git_authorization.test.mjs .agents/tools/hook_candidate.test.mjs
node_modules/.bin/eslint.cmd .agents/tools/git_authorization.mjs .agents/tools/git_authorization.test.mjs .agents/tools/record_git_authorization.mjs .agents/tools/hook_candidate.test.mjs .codex/hooks/policy_guard.mjs
~~~

测试包含授权正例及记录、内容、索引不一致负例；完整Hook协议在隔离fixture运行。真实Git提交结果另见Git历史与[交付报告](../DELIVERY.md)，模拟正例不代替真实提交。

旧Hook的HUMAN_ONLY规则拒绝直接补丁后，Bean手动执行[Apply-HookUpdate.ps1](Apply-HookUpdate.ps1)完成安装。脚本核摘要并备份至.artifacts/agent-system/hook-backup/，重复应用遇到内容变化即停止。候选文件保留为本次快照，不是第二份日常维护入口；以后维护正式Hook需重新核对用户授权和机器限制。
