# PRD：企业智能中枢 AI 架构演进第二步 — 业务级多 Agent + Skill 编排平台

> 状态：APPROVED（Phase 2 基线） | 归属能力：AI 决策 / 自动化执行 / 知识管理（Enterprise Intelligence Hub）
> 关联服务：`api/ai-agent-service`（端口 `8094`） + `web/apps/agent`（端口 `3008`）

---

## 1. 背景与目标

在第一步完成 `ai-gateway-service`（动态模型路由、安全护栏、用量审计）与 `kb-service`（知识库、本体、RAG、LLM Wiki、黄金评测）边界拆解后，平台已具备统一的模型调用底座与知识底座。

第二步旨在建设业务级 **多 Agent + 渐进式 Skill 编排平台**，面向企业知识问答、监控排障与跨服务任务协同场景，提供可配置、可观测、可审批、防越权的多智能体协作闭环：

1. **统一编排**：支持专职 Agent（`SPECIALIST`）直跑与主控 Agent（`SUPERVISOR`）多轮任务拆解与路由委派。
2. **渐进式 Skill（Progressive Disclosure）**：首轮仅向模型注入挂载 Skill 的轻量目录（`name + description`），降低上下文 Token 消耗与工具幻觉；命中后再通过内置 `load_skill(code)` 动态拉取完整 `instructions_md` 并解锁关联 Tool。
3. **安全与可控**：
   - 模型调用 100% 经 `ai-gateway-service`，严禁直连外部 LLM；
   - 跨服务 Tool 调用强制透传发起用户身份与签名，实际可执行权限 = 「当前用户权限 ∩ Agent 工具白名单」；
   - `WRITE` 类高危工具强制 Human-in-the-Loop 挂起审批，经用户点击确认后才继续执行；
   - 强制 `max_steps`（默认 12，上限 20）、工具超时与单次 Token 预算熔断。

---

## 2. 非目标（Out of Scope）

1. **禁止任意脚本执行**：业务 Skill 仅支持声明式 Markdown SOP + 已注册平台 HTTP Tool/MCP 组合，**不支持**上传或沙箱执行任意 Shell / Python 脚本。
2. **不自建模型配置或向量库**：模型供应商配置、AES 密钥、护栏与配额复用 `ai-gateway-service`；知识检索与本体查询复用 `kb-service`。
3. **不开放无网关直连**：生产流量统一经 `admin-gateway`（`/api/agent/**`）鉴权与签名转发。

---

## 3. 核心用户故事与功能清单

| 编号 | 角色 | 能力诉求 |
|---|---|---|
| US-01 | 平台管理员 | 配置专职 Agent 与 Supervisor 主控 Agent（人设、模型别名、关联知识空间、`max_steps`、挂载 Skill 与工具白名单）。 |
| US-02 | 知识/业务运营 | 管理声明式 Skill（Markdown SOP 编辑、草稿/发布流转、绑定平台 Tool、标准 `SKILL.md` 导入导出）。 |
| US-03 | 终端业务用户 | 在「多 Agent 对话与轨迹工作台」选择单 Agent 或 Supervisor 发起 SSE 流式对话，实时查看思考、加载 Skill、调用 Tool 步骤条，并可随时停止生成。 |
| US-04 | 终端业务用户 | 当 Agent 触发 `WRITE` 类工具时，对话流挂起并展示内联人工确认卡片；确认后继续执行，拒绝则安全终止并保留轨迹。 |
| US-05 | 审计/排障人员 | 在右侧玻璃拟态抽屉回放任意历史会话的完整步骤轨迹（Step、Agent、Skill、Tool 入参/出参摘要、审批结果、耗时与 Token 消耗）。 |

---

## 4. 验收标准（Given-When-Then）

1. **AC-01 渐进式 Skill 加载**
   - **Given**：Agent 挂载了已发布的 Skill `kb-qa-sop`（绑定只读 Tool `kb_hybrid_search`），初始上下文未注入 `instructions_md`。
   - **When**：发起对话询问知识库问题，模型决定调用 `load_skill("kb-qa-sop")`。
   - **Then**：编排引擎向模型返回完整 `instructions_md` 并解锁 `kb_hybrid_search`，SSE 推送 `skill_loaded` 事件，`ai_agent_step` 落盘记录该步骤。
2. **AC-02 `WRITE` 工具人工确认挂起**
   - **Given**：Agent 拥有 `WRITE` 级别工具（如变更操作），状态机处于 `RUNNING`。
   - **When**：模型决策调用该 `WRITE` 工具。
   - **Then**：引擎不直接执行目标 HTTP 请求，而是将 `ai_agent_run.status` 置为 `WAITING_APPROVAL`，步记录 `approval_status = PENDING`，SSE 推送 `approval_required` 事件；仅当用户调用 `/api/agent/runs/{runId}/approve`（`approved=true`）后才继续执行并返回后续结果。
3. **AC-03 `max_steps` 防死循环熔断**
   - **Given**：Agent 配置 `max_steps = 3`（上限不超过 20）。
   - **When**：编排循环达到第 3 步仍未结束。
   - **Then**：引擎立即终止后续推理/工具调用，将 `ai_agent_run.status` 置为 `ABORTED`，返回已完成部分结果与熔断提示。
4. **AC-04 跨租户与权限交集拦截**
   - **Given**：租户 A 用户尝试操作或运行租户 B 的 Agent/Run，或 Agent 白名单包含当前用户无权访问的 Tool。
   - **When**：发起请求或工具调用。
   - **Then**：跨租户直接拒绝（403/404）；跨服务 Tool 调用透传签名后的 `X-Tenant-Id` / `X-User-Id` / `X-Acl-Roles`，下游按用户真实权限校验，且不在 Agent 白名单内的 Tool 严禁触发。
5. **AC-05 标准 `SKILL.md` 导入导出**
   - **Given**：符合 YAML frontmatter（`name`、`description`、可选 `code`/`tools`）+ Markdown 正文的 `SKILL.md` 文本。
   - **When**：调用 Skill 导入接口或导出接口。
   - **Then**：正确解析元数据与 SOP 正文入库，或导出为标准 `SKILL.md` 格式；不解析执行任何嵌入式脚本。
