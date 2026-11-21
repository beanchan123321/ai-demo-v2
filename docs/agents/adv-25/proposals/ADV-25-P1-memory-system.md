# ADV-25-P1 · V2 跨 AI 工具共享 memory 体系与策略变更流程修订

- proposal_id: ADV-25-P1
- 来源任务: ADV-25（V2 搭建跨 AI 工具共享 memory）
- 提出者: main_orchestrator（/root）
- 日期: 2026-11-21
- 状态: APPROVED（Bean 2026-11-21 批准：4.2/4.4 候选文本按原文生效；V1 全部导入；memory/ 纳入 git——批准记录见 docs/agents/approvals/ADV-25-approved.json）

## 1. 当前规则

1. Hook 写路径白名单 `.codex/hooks/policy_guard.mjs` 的 `WRITE_ALLOW` 不含 `memory/`；向 memory/ 写文件被 PreToolUse 直接拒绝（ADV-25 会话实测，deny 原文：「越界写入：memory/.codex_probe.tmp 不在允许的仓库路径白名单内」）。
2. `.codex/hooks/` 属于 `HUMAN_ONLY` 自保护路径，Hook 无法用补丁修改自身；现行修订模式为 hook-update-v2 先例：Agent 准备候选文件 + Apply 脚本（哈希校验+备份），用户授权后由 Agent 执行脚本，人工仅保留 `/hooks` re-trust。
3. Notion 7.4「变更流程」现行要求人工修改 Hook 并重新 trust；与 Bean 2026-11-21 新口径冲突：「不应该由人工修订，应该咨询人，得到同意自动修订」。
4. V1 经验存量：仓库内 `memory/workbuddy-project/`（按日期工作日志）与 `~/.codex/memories/imported/zcode/projects/ai-demo-01bdbc04fb88a1b6/`（38 篇主题笔记，含 MEMORY.md 一行式索引）。

## 2. 实际文件与失败证据

| 证据 | 位置/内容 |
| --- | --- |
| Hook 拒绝记录 | ADV-25 会话 apply_patch 调用被 PreToolUse 拒绝，规则出处标注 Notion 7.4 |
| 白名单定义 | `.codex/hooks/policy_guard.mjs` WRITE_ALLOW 数组（当前 SHA256 5017d11b…92905） |
| 自保护定义 | 同文件 `HUMAN_ONLY = [".codex/hooks/", ".codex/hooks.json", ".env", ".env."]` |
| 可复用先例 | `docs/agents/hook-update-v2/`（README + Apply-HookUpdate-v2.ps1 + 候选 policy_guard.mjs） |
| 授权机制先例 | `.agents/tools/git_authorization.mjs`：用户原话+操作+文件清单+有效期，Hook 校验放行 |
| V1 记忆索引 | `~/.codex/memories/imported/zcode/projects/ai-demo-01bdbc04fb88a1b6/MEMORY.md` |

## 3. 问题影响

1. V1 沉淀的工程经验（部署坑、根因复盘、中间件陷阱、安全链路）无法进入 V2 仓库，多个 AI 工具（Codex/Claude/Cursor 等）没有统一共享入口，跨会话经验重复丢失。
2. 策略变更要求人工改文件，与用户已定口径冲突；每次 Hook 扩域都要人肉搬运，变更成本高且容易出现「人工改完与候选不一致」的偏差。

## 4. 建议文本

### 4.1 新增 memory/ 体系（仓库结构）

~~~
memory/
  INDEX.md                # 唯一入口：每篇一行（主题 | 一句话结论 | 来源 | 最后验证日期）
  notes/                  # 主题笔记：模式类经验、决策复盘、坑与修法
    <topic-slug>.md
  archive/v1/             # V1 导入存档：环境绑定类原样保留，只读
    <v1-slug>.md
~~~

笔记正文固定四段：现状 / 根因 / 结论 / 复用条件；环境类信息必须标「最后验证日期」。

### 4.2 AGENTS.md 新增「项目 memory 约定」段落（候选文本）

> ## 项目 memory（跨 AI 工具共享）
> - 接到 ai-demo-v2 任务先读 `memory/INDEX.md`，按需读相关主题笔记；memory 是经验不是规范，与 docs/standards 冲突时以规范为准。
> - 任务收尾时，执行单元将可复用经验写入 `memory/notes/<topic>.md` 并更新 INDEX.md（追加，不覆盖他人条目；同目录唯一写者约束照旧）。主控负责去重与索引一致性。
> - 部署/环境类记忆使用前必须重新核实当前环境（继承 V1 索引的既有警示）；过期内容标注 DEPRECATED 并注明替代条目，不静默删除。
> - V1 存量经验分类导入：模式类改写进 notes/，环境类进 archive/v1/。

### 4.3 Hook 白名单修订（候选 diff，唯一改动）

`.codex/hooks/policy_guard.mjs` WRITE_ALLOW 数组头部新增一行（含注释），其余逻辑零改动：

~~~diff
   // 2026-11-21 ADV-13 微服务化：v1 对齐迁移后的多模块写域（common + api 三服务 + gateway 一网关）
   "common/", "api/", "gateway/",
+  // 2026-11-21 ADV-25：跨 AI 工具共享项目经验 memory 体系
+  "memory/",
~~~

### 4.4 Notion 7.4「变更流程」修订（候选文本，替换第 1 条并新增第 6 条）

> 1. Agent 准备修订包（候选文件、Apply 脚本、前后 SHA256、影响与补偿说明）并向用户咨询；用户明确同意后，主控将真实原话记录为策略授权记录（`.artifacts/agent-system/policy-authorization.json`：approved_by/source_quotes/scope/target/candidate_sha256/expires_at），由 Agent 执行 Apply 脚本自动落地（脚本校验现行/候选哈希与授权记录后才写入，备份至 `.artifacts/agent-system/hook-backup/`）。人工仅保留 `/hooks` 重新 trust（Codex CLI 机制要求）。
> 6. 策略授权记录是会话指令转录不是身份签名；Apply 脚本哈希不匹配、授权缺失/过期/范围不符时必须拒绝执行并保留证据。

## 5. 正反例

正例：任务收尾写入 `memory/notes/nacos-config-republish.md` → Hook 白名单放行 → INDEX.md 追加一行。
反例 1：向 `memory/../docs/` 越界或写 `memory/.env` 类敏感内容 → 密钥正则/路径校验拒绝。
反例 2：无策略授权记录直接运行 Apply-HookUpdate-v3.ps1 → 脚本校验拒绝；现行/候选哈希任一不符 → 拒绝并要求重审。

## 6. 检查命令与预期

| 命令 | 预期 |
| --- | --- |
| `node --check .codex/hooks/policy_guard.mjs`（候选副本） | exit 0 |
| 事件注入 fixture：memory/notes/x.md 补丁 | allow |
| 事件注入 fixture：`.env` 补丁 | deny（HUMAN_ONLY 保留） |
| 事件注入 fixture：unknown/foo.txt 补丁 | deny |
| `py -3 .agents/tools/verify_agents.py` | 文件语法/引用/批准摘要通过 |
| `Get-FileHash` 现行 vs Before / 候选 vs After | 全部一致才可 Apply |

## 7. 迁移风险

1. memory/ 成为越权写入新面：白名单仅放行该目录，密钥正则与删除禁令继续覆盖；INDEX.md 与 notes/ 属共享文件，靠唯一写者纪律 + 审计 jsonl 兜底。
2. V1 经验带过期环境信息：导入时按「模式类/环境类/混合」三档分类（分类由独立探查产出），环境类入 archive 并强制标验证日期。
3. 自动修订被滥用为绕过审批：Apply 脚本前置校验策略授权记录；Hook 的 HUMAN_ONLY 不放开，策略自保护保持双层。

## 8. 受影响角色与待决点

| 角色 | 影响 |
| --- | --- |
| main_orchestrator | 提案与整合写者；执行 Apply（获批后）；维护 INDEX |
| tech_writer | AGENTS.md/Notion 7.4 文本最终校对与同步 |
| security_engineer | 复核自动修订机制的补偿措施 |
| acceptance | 独立复核 memory 体系落地与验证证据 |

待决点：① 4.2/4.4 候选文本是否按原文批准；② V1 导入范围（全部 38 篇或仅模式类+混合类）；③ memory/ 是否纳入 git 提交（建议纳入，经验进版本历史）。

## 9. 修订包当前验证证据（2026-11-21，Apply 前）

| 项 | 结果 |
| --- | --- |
| 候选语法 `node --check` | PASS |
| `git diff --no-index` 现行 vs 候选 | 仅 +2 行（注释 + `"memory/",`） |
| 哈希基线 | Before=5017d11b…92905（现行实测一致）；After=445f9dbb…14f97a（候选实测） |
| 隔离 fixture（test-fixture.ps1，临时目录事件注入） | 6/6 PASS：memory/notes 放行、pom.xml 放行、.env 拒绝、未知路径拒绝、git status 放行、git push 拒绝 |
| V1 记忆分类（独立探查产出） | 37 篇正文：模式类 12 / 混合 16 / 环境类 9；Top5 改写建议见任务报告 |

Apply 脚本前置校验：策略授权记录（approved_by=Bean + source_quotes + scope=hook-write + candidate_sha256 + 可选有效期）→ 现行哈希 → 候选哈希 → 备份 → 写入 → 复验。任一失败即中止。
