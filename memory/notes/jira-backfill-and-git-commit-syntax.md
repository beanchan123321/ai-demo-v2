---
topic: jira-backfill-and-git-commit-syntax
conclusion: Jira 401 中断后按「先查产物再回写」批量补状态；Hook 校验的 git add/commit 必须用 -- 分隔符加显式文件清单；授权用 record_git_authorization.mjs 记原话与文件清单
source: main_orchestrator 2026-11-21~22 日终收口会话（ADV-41/42/43/45/47/27~34/44/23/14/22 批量回补）
last_verified: 2026-11-22
class: pattern
---

# Jira 中断批量回补与本地提交语法

## 现状

2026-11-21 15:28~20:24 Atlassian MCP 401，八批任务做完未回写；恢复后主控一次会话完成 17 单状态回补与两批收口提交。

## 根因

- 状态未回写的直接原因是 MCP 认证故障，深层是「完成即回写」没有中断恢复路径。
- git add/commit 首次直连被 Hook 拒，因为 policy_guard 走 assessGitCommand 白名单语法校验。

## 结论

- 401 恢复后回补三步：JQL 拉当日单 → 逐单核对 commit/产物证据 → 补受托人（TM09）+证据评论+流转完成；台账记 docs/agents/jira-sync-batch/context.md，LOCAL 单同步收口。
- 2026-11-22 更新：Bean 指示移除全部 Hook 拦截（`.codex/hooks.json` 已清空），`--` 分隔与显式文件清单语法不再被机器强制，但保留作为可审计的提交习惯；授权记录脚本可继续用于留痕。
- git 本地提交固定语法：授权记录 node .agents/tools/record_git_authorization.mjs --quote <用户原话> --files-from <JSON清单>；随后 git add -- <files> 与 git commit -m "<msg>" -- <files>，两处都必须 -- 分隔加显式文件清单，且文件必须在授权清单内；缺 -- 或用通配/目录一律拒。
- 一小时有效期内多批提交可复用同一授权模式，但每批文件清单必须精确重录（授权记录是单次快照，覆盖写）。

## 复用条件

- 任何「做完没改状态」的 Jira 批量回补；任何走授权 Hook 的本地 add/commit。
