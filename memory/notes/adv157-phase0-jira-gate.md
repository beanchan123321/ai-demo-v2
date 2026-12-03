---
topic: Phase 0 Jira 前置门禁（规范 + Schema + Hook 硬拦截）
jira: ADV-157
date: 2026-12-03
status: PASS
---

# ADV-157：把「先建单再动手」从口头约定变成三层硬拦截

## 现状

此前 Jira-first 只写在规范里（TM-10 / SPEC-TASK-MANAGEMENT-09），缺少机器校验。后续会话在上下文压缩或跨单元切换时容易直接改业务代码，跳过建单/绑单/流转，导致任务管理形同虚设。

## 实现（三层，缺一层就会退化）

1. **规范层**：`AGENTS.md` 顶部新增 `### Phase 0：Jira 任务前置门禁（硬拦截，不可跳过）`，三段式 `who_am_i` 验权 → `project = ADV` JQL 查重 → 建单/绑单（显式受托人）→ 流转进行中；覆盖 `api/common/gateway/web/ops` 与 `cross_role=true`；Jira 不可达仅允许 `LOCAL-YYYYMMDD-SLUG` + `jira_unreachable` + `sync_todo`，禁止编造 `ADV-xxx`。
2. **Schema + 校验器**：`agents/task-packet.schema.json` 增 phase0 结构；`.agent/tools/agent_core.py` 对业务写域/跨角色任务包校验 provider、真实单号、`status=IN_PROGRESS`、非空 assignee、`verification` 含 `who_am_i`+`jql`、Jira 路径必带 `parent_key`+`duplicate_check`，任一不满足即 FAIL。
3. **Hook**：`.codex/hooks/phase0_guard.mjs` 双入口——PreToolUse 拦 `apply_patch/Edit/Write`，`--git` 模式拦 pre-commit 暂存区；`install_phase0_hook.ps1` 装 `.git/hooks/pre-commit` 并保留既有 `post-commit`。

## 关键设计（避免门禁被自己绕过）

- **授权只看 `scope.write` 覆盖**：Hook 的 `authorize()` 先用 `scope.write` 过滤覆盖该路径的任务包，再校验 phase0 与 `status ∈ {READY, RUNNING}`。因此审计型任务包（如 ADV-157 自身）即使保持 RUNNING，只要 `scope.write` 不含业务路径，就无法授权业务写入；反过来 `scope.forbidden` 不是唯一防线，真正生效的是 `scope.write` 白名单。
- **已完成任务包不再授权**：校验器拒绝 `status=COMPLETED` 的包，防止老单被复用为长期通行证。
- **审计留痕**：每次判定写 `.artifacts/ai-agents/phase0-guard.jsonl`，写失败不改变放行/拒绝结论。

## 复用条件

- 新业务任务包必须写 `phase0`（真实 ADV 单号 + `IN_PROGRESS` + 受托人 + 验权/查重证据 + `parent_key` + `duplicate_check`），且 `scope.write` 显式列出将要改的业务路径。
- 纯治理改动（文档/规范/hook/schema/memory）不需要 phase0；Hook 只对业务写域路径判定。

## 环境陷阱（本机实测）

- `python` 在 PATH 上指向 LibreOffice 自带解释器，直接跑脚本会以 `-1073741515`（STATUS_DLL_NOT_FOUND）静默失败；用 `py -3`（Python 3.13.1）执行仓库 Python 工具。
- `bash` 在本机不可用（WSL 无 `/bin/bash`），工具调用一律走 PowerShell。
- `task_packet.py` 无 `validate` 子命令，直接把包路径作为参数：`py -3 .agent/tools/task_packet.py agents/tasks/<packet>.json`。

## 结论

Hook 单测 10/10、校验器单测 11/11、任务包校验 PASS、`--git` 自检 exit 0；stdin 实测业务路径 deny、`docs/**` 放行。`verify_agents.py` 1848 项中仅 `docs/architecture/data/DICTIONARY.md` 批准哈希不一致，属工作区既有未提交修改（上次提交 ADV-156），未纳入本单。
