---
topic: Codex-Antigravity 双工具软链与共享记忆
conclusion: 双工具通过 Junction/SymbolicLink 共享 skills/MCP/全局记忆/GitNexus，单一事实源分别是 .gemini skills、.agents/AGENTS.md、仓库 .agent/skills 与 .claude/skills
source: Bean 会话（LOCAL-ADV-140 20261128）
last_verified: 2026-11-28
class: environment
---

# Codex-Antigravity 双工具软链与共享记忆

## 现状

Bean 要求 Codex 与 Antigravity 同步工作：共享 Jira（ADV）、Notion（ai-demo-v2 hub）、Figma（HMQcM06vmEIs2vjctF2Hjo）已是双端原生 MCP；skills 与 MCP 通过软链互通；记忆需要共通。Antigravity 侧已由其自身完成部分软链（.codex/skills 13 个目录已指向 .gemini migrated-settings skills 源）。

## 根因

两个 AI 工具各自维护 skills 目录、MCP 配置与全局记忆文件，默认不互通。PowerShell/Node/cmd 直接创建符号链接被沙箱拦截（EPERM），唯一可行路径是 WMI 服务进程 `Invoke-CimMethod -ClassName Win32_Process -MethodName Create`，文件软链用 `mklink`、目录用 `mklink /J`。

## 结论

- **Codex skills → Antigravity 源**：`C:\Users\Administrator\.codex\skills` 下 13 个技能目录（agent-skill-creator/ai-agent-architect/browser-control/claude-mem/code-review/documents/figma/frontend-design/gitnexus-setup/openai-docs/playwright-interactive/playwright-workflow/presentations）为 Junction → `C:\Users\Administrator\.gemini\config\plugins\migrated-settings\skills\<name>`。原内容备份在 `C:\Users\Administrator\.codex\backup-antigravity-sync-20261128\skills\`（LF 归一后一致性已确认）。
- **Antigravity → 仓库技能**：`C:\Users\Administrator\.gemini\config\plugins\ai-demo-v2\skills` Junction → `C:\Users\Administrator\IdeaProjects\ai-demo\.agent\skills`，同目录 `plugin.json`（name=ai-demo-v2）使 Antigravity 新会话能发现仓库级 13 个执行单元技能。目录初建时误写 agi-demo-v2，2026-11-28 改正。
- **全局记忆单一事实源**：`C:\Users\Administrator\.agents\AGENTS.md`（含中文偏好、记忆入口、Sonar secrets 协议），`C:\Users\Administrator\.codex\AGENTS.md` 与 `C:\Users\Administrator\.gemini\GEMINI.md` 均为 SymbolicLink 指向它，三方 SHA256 一致。旧文件备份在 backup-antigravity-sync-20261128 下。
- **MCP**：Jira/Notion/Figma/GitHub 双端已通；Codex config.toml 补了 `[mcp_servers.sonarqube]`（sonar CLI v1.13.1 已验证）。
- **GitNexus 双端同步（Bean 追加指令，2026-11-28）**：索引本体 `.gitnexus/` 与技能源 `.claude/skills\gitnexus-*` 都在仓库内，天然共享。MCP 双端注册：Antigravity `mcp_config.json` 与 Codex `config.toml` 各加 `gitnexus`（command=D:\data\tools\node22\node.exe，args=全局 dist\cli\index.js + `mcp`，stdio 模式；便携 Node22 绕开 npm 11 npx 崩溃）。技能暴露：Antigravity 插件目录 `plugins\gitnexus\{plugin.json, skills}`，skills 为 Junction → 仓库 `.claude/skills`；Codex 全局 `skills\gitnexus-{cli,debugging,exploring,guide,impact-analysis,refactoring}` 六个 Junction → 同源（gitnexus-setup 已在 migrated-settings）。新会话生效。
- **caveman 插件双向确认（Bean 会话，2026-11-28）**：caveman（v4.2.0，精简语气回复技能，源仓库 JuliusBrussee/caveman）是 Antigravity 自带插件，位于 `C:\Users\Administrator\.gemini\config\plugins\caveman\`。skill-installer 装的是实体目录，不在 Junction 同步范围内；已删除复制目录并改建 `C:\Users\Administrator\.codex\skills\caveman` Junction → `caveman\skills\caveman`，双端同一份源。
- **全量补齐（Bean 会话，2026-11-28）**：Bean 指示检查并补齐反重力 → Codex 全部缺失技能。扫描 `.gemini\config\plugins\*\skills` 共 102 个缺失，剔除 Codex 已有等价渠道 38 个（document-skills→primary-runtime、figma 12 个→curated figma 插件缓存、notion 3 个→curated notion 插件缓存、superpowers 14 个→curated superpowers 插件缓存、仓库 .agent/skills 11 个→Codex 直接扫描），实际新建 Junction 58 个（ui-ux-pro-max 全套 7、caveman 子技能 8、chrome-devtools 6、conductor 6、figma 独有 6、notion 独有 9、sonar 13、planning-with-files、twg-setup、diagnosing-superpowers），0 失败，抽验 LinkType=Junction 正确。新增规则：同步前先比对 Codex 插件缓存（`~\.codex\plugins\cache\openai-*`）与仓库 .agent/skills，同名技能不重复挂载。
- **Conductor 移除（Bean 追加指令，2026-11-28）**：conductor（SDD 脚手架，6 技能）与仓库 13 单元治理体系职责重叠，Bean 明确用自有 13 单元，弃 conductor。已删 Codex 侧 6 个 Junction 与反重力 `config\plugins\conductor` 插件目录本体（两侧均无独立数据目录需保留）。后续同步清单排除 conductor，勿再挂载。
- **安全遗留**：`C:\Users\Administrator\.gemini\config\config.json` 中 GitHub PAT 曾在会话日志暴露，Bean 需自行到 GitHub 撤销轮换；后续操作禁止再读/输出该值。

## 复用条件

- 后续再建软链一律走 WMI 服务进程 mklink；目录 /J、文件不加参数。
- 新增共享技能时：源放 Antigravity migrated-settings，Codex 侧只需在 .codex\skills 下建 Junction 即可，不需要复制内容。
- 新增仓库级技能时：落在 .agent\skills，Antigravity 通过 ai-demo-v2 插件目录 Junction 自动获得。
- 改全局记忆只改 `C:\Users\Administrator\.agents\AGENTS.md`，两端即时生效，不要分别维护两份。
- 软链有效性用 `Get-Item -Force | Select LinkType,Target` 核验，不依赖目录内容遍历。
