# 技术架构与契约设计：多 Agent + Skill 编排服务（`api/ai-agent-service`）

> 状态：APPROVED | 关联 PRD：[ADV-PHASE2-ai-agent-platform.md](../../prd/ADV-PHASE2-ai-agent-platform.md) | 端口：`8094` | 路由前缀：`/api/agent/**`

---

## 1. 服务定位与依赖边界

`ai-agent-service` 是企业智能中枢的**业务级多 Agent 与声明式 Skill 编排服务**：

- **向上**：接入 `gateway/admin-gateway`（`/api/agent/**`），由网关完成 JWT 鉴权、`X-User-Id` / `X-User-Ts` / `X-User-Sig` 签名注入与 `X-Tenant-Id` 透传；SSE 接口（`/api/agent/runs/stream`）豁免网关 SM4 响应加密。
- **向下（AI 推理）**：所有大模型 Chat 推理 100% 通过 `http://ai-gateway-service:8093/internal/ai/v1/chat/completions`（带 `X-Internal-Token`、`X-Tenant-Id`、`X-Caller-Service: ai-agent-service`、`X-Biz-Scene`、`X-Trace-Id`），**严禁**直连外部模型厂商或存储 API Key。
- **向下（平台能力 Tool）**：通过 `RestClient` 调用 `kb-service`（`8092`）、`monitor-service`（`8091`）等已注册 Tool 端点。
- **独立持久化**：MySQL 独立库 `ai_agent`，使用 Flyway 独立历史表 `flyway_schema_history_ai_agent_service`。

---

## 2. 运行时状态机（Run & Step）

### 2.1 `ai_agent_run.status` 状态机

```mermaid
stateDiagram-v2
    [*] --> RUNNING : 启动对话 /runs/stream
    RUNNING --> WAITING_APPROVAL : 命中 WRITE 级别 Tool
    WAITING_APPROVAL --> RUNNING : 用户确认 (/runs/{runId}/approve, approved=true)
    WAITING_APPROVAL --> ABORTED : 用户拒绝 (/runs/{runId}/approve, approved=false)
    RUNNING --> COMPLETED : 输出最终答案 (finishReason=stop)
    RUNNING --> ABORTED : 达到 max_steps / Token 预算超限 / 用户主动停止
    RUNNING --> FAILED : 不可恢复异常
```

### 2.2 核心保护护栏

1. **步数熔断**：`effectiveMaxSteps = Math.min(Math.max(agent.maxSteps, 1), 20)`，默认 `12`。超过即置 `ABORTED` 并返回已完成步骤摘要。
2. **Token 预算**：单次 Run 默认预算 `tokenBudget = 32000`，每次调用 `ai-gateway-service` 累加 `prompt_tokens + completion_tokens`，超限即熔断。
3. **Tool 超时**：跨服务 HTTP Tool 调用连接超时 `3s`、读取超时 `15s`；单步异常记入 `ai_agent_step` 并反馈给模型或降级结束。

---

## 3. 渐进式 Skill 加载（Progressive Disclosure）

1. **初始上下文构建**：查询当前 Agent 挂载的 `status = PUBLISHED` 的 Skill，仅注入轻量目录：
   ```text
   Available Skills (call load_skill(code) to read SOP and unlock tools):
   - <skill.code>: <skill.description>
   ```
   不注入 `instructions_md`，也不把仅绑定在未加载 Skill 下的 Tool 暴露给模型。
2. **动态加载**：模型发出工具调用 `load_skill`（参数 `code`）后，编排器校验该 Skill 是否挂载于当前 Agent 且已发布，返回 `instructions_md`，同时将 `ai_skill_tool_rel` 绑定的 Tool 合并进当前 Run 的 `unlockedToolCodes` 集合中，并通过 SSE 推送 `skill_loaded` 事件。
3. **Supervisor 委派**：`role_type = SUPERVISOR` 的 Agent 可调用内置工具 `delegate_agent(agentCode, task)` 与 `kb-service` 本体类工具 `ontology_class_list`，委派给同租户下已启用的 `SPECIALIST` 子 Agent 执行子任务并汇总结果（子任务计入总 `max_steps` 预算）。

---

## 4. 权限交集与跨服务身份透传契约

1. **权限交集公式**：
   `可执行 Tool 集合 = (Agent 显式白名单 ai_agent_tool_rel ∪ 已加载 Skill 绑定 ai_skill_tool_rel) ∩ ToolRegistry(enabled=true) ∩ 当前用户角色权限`
   - 若 Tool 为 `WRITE` 级别，即使在白名单中，也必须进入 `WAITING_APPROVAL` 状态挂起等待用户点击确认。
2. **内部签名透传**：
   `ai-agent-service` 调用下游 `kb-service` / `monitor-service` 时，读取当前 `UserContext` 中的 `tenantId`、`userId`、`aclRoles`，使用共享 `aidemo.internal-token` 按 `IdentitySigner` 同构算法现算 `X-User-Ts` 与 `X-User-Sig`（`HMAC-SHA256(userId + ":" + ts, internalToken)`），连同 `X-Tenant-Id`、`X-User-Id`、`X-Acl-Roles`、`X-Trace-Id` 一起透传，确保下游按发起用户真实数据权限执行（如 `kb_base` 可见空间校验），绝不越权提权。

---

## 5. 接口契约规范（POST 防参数泄露 + `@OperationLog`）

遵循仓库工程红线（`.agent/rules/backend-standards.md`）：
- 所有业务查询、列表、详情与操作接口统一使用 `POST` + JSON Body（无敏感 URL Query 参数）；
- 全部 Controller 类级与方法级标注 `@OperationLog(module, operation, description)`；
- 全部 MyBatis SQL 统一落盘 `src/main/resources/mapper/*Mapper.xml`，参数使用 `#{}`。

### 核心端点清单
- **Agent 管理**：`/api/agent/agents/list`、`/api/agent/agents/detail`、`/api/agent/agents/create`、`/api/agent/agents/update`、`/api/agent/agents/toggle`、`/api/agent/agents/delete`
- **Skill 管理**：`/api/agent/skills/list`、`/api/agent/skills/detail`、`/api/agent/skills/create`、`/api/agent/skills/update`、`/api/agent/skills/publish`、`/api/agent/skills/import-md`、`/api/agent/skills/export-md`、`/api/agent/skills/delete`
- **Tool 注册表**：`/api/agent/tools/list`、`/api/agent/tools/toggle`
- **内容版本管理**：`/api/agent/contents/list`、`/api/agent/contents/detail`、`/api/agent/contents/save-draft`、`/api/agent/contents/publish`、`/api/agent/contents/rollback`、`/api/agent/contents/archive`、`/api/agent/contents/history`、`/api/agent/contents/import-answer-templates`、`/api/agent/contents/import-messages`、`/api/agent/contents/evict-cache`（网关侧权限码 `agent:content:manage`）
- **运行与轨迹**：
  - `POST /api/agent/runs/stream`（`text/event-stream`，事件：`thinking` / `skill_loaded` / `tool_call` / `tool_result` / `approval_required` / `token` / `done` / `error`）
  - `POST /api/agent/runs/approve`（含 `runId`、`stepId`、`approved`、`comment`，兼容 `/api/agent/runs/{runId}/approve`）
  - `POST /api/agent/runs/cancel`（主动停止生成）
  - `POST /api/agent/runs/list`（历史运行列表）
  - `POST /api/agent/runs/steps`（轨迹步骤回放，兼容 `/api/agent/runs/{runId}/steps`）


---

## 6. Phase 2.5 生产级加固与性能优化架构

1. **快慢模型分离**：`ai_agent.router_model_alias`（默认 `intent-fast`）专职负责意图路由与 Skill 匹配；`model_alias` 负责深度推理与最终答案汇总。
2. **JDK 25 虚拟线程并发读**：同一轮决策包含多个 `READ` 工具时，通过 `Executors.newVirtualThreadPerTaskExecutor()` 并发调用（手动捕获/清理 `TenantContext`），单工具超时独立控制。
3. **ToolResultTrimmer 上下文保护**：工具出参自动裁剪冗余字段并截断至 `<= 4096` 字节，超限标记 `guardrail_action = TRIMMED`。
4. **Checkpoint 断点续跑 + 写操作强幂等**：每步落盘 `ai_agent_step` 并更新 `ai_agent_run.checkpoint_json` & `last_step_no`；支持 `GET /api/agent/runs/{runId}/stream` SSE 断线复播/续跑；`WRITE` 工具自动携带 `X-Idempotency-Key: <runId>:<stepNo>` 防止重复副作用。
5. **同参死循环检测 & 单步 Replay**：同一 `(agentCode, toolCode, argsHash)` 连续触发 > 2 次立即中止；管理员可通过 `POST /api/agent/runs/{runId}/replay?fromStepNo=N` 从历史 Checkpoint 创建分支重跑，不覆盖原记录。
6. **Spring AI 2.1 / MCP 动态发现**：租户可在 `ai_mcp_server` 注册 `SSE` / `STREAMABLE_HTTP` MCP Server（密钥 AES-GCM 加密存储，永不明文回显）；同步 `tools/list` 入 `ai_tool_registry` 默认 `enabled=false, risk_level=WRITE`。

---

## 7. 提示词 / 配置 / 代码 的三层边界

编排层同时存在「Agent 该怎么想」「部署事实是什么」「引擎协议怎么走」三类内容。混在一起会导致：改一句口径要重新编译、同一规则在 Java 字符串和提示词里各写一份、换一个专家要改代码分支。

### 7.1 归属规则

| 内容类型 | 判据 | 载体 | 例子 |
| --- | --- | --- | --- |
| **Agent 行为指令** | 会改变模型「怎么想、怎么答」，且只对某个 Agent 成立 | `ai_agent.system_prompt`（Flyway 迁移） | 字段解释优先级、相对时间解析、不得向用户索要 datasetId、占位符禁令、收到校验信号后如何重写 |
| **部署能力词表** | 换环境/换承接方要变，但不改变 Agent 的推理方式 | `application.yaml`（`ai-agent.*`） | 能力→承接专家、动作词→访问路径、主管禁用工具、数仓专家编码、只读动作白名单 |
| **模型可见反馈文案** | 由引擎在运行时生成并回灌给模型，措辞本身是契约 | `application.yaml`（`ai-agent.feedback.*`） | 同参委派/同参工具熔断、越权工具拒绝、datasetId 不在可见清单、枚举/字段校验提示 |
| **引擎协议与通用语法** | 与业务无关，换任何领域都成立 | Java 代码 | ReAct JSON Schema、`{key}` 模板填充、哈希去重、日期区间换算、字段名启发式 |

### 7.2 本轮落地

1. 删除 Java 里复制的「数据集查询强制流程」整段提示词：它与 `dw-data-specialist` 提示词第 1–11 条重复，属于典型双事实源。行为规则只保留在提示词（V24 补齐时间口径、总数口径、多数据集选择）。
2. 三处「系统纠正」改为**校验信号**：代码只发 `[校验未通过] UNFILLED_PLACEHOLDER`、`[校验未通过] MISSING_AGGREGATE_RESULT`、`[工具上限]`，收到信号后的动作写在提示词第 19–21 条。代码从「写作文」退回「做校验」。
3. `dw-data-specialist` / `admin-ops-specialist` / `kb-qa-specialist` 三个承接编码从 Java 常量迁到 `ai-agent.dataset-specialist-code`、`ai-agent.user-access-specialist-code`、`ai-agent.ontology-dispatch-specialist-codes`。
4. 15 条模型可见反馈文案迁到 `ai-agent.feedback.*` 模板，代码只填充 `{tool}` / `{times}` / `{action}` / `{column}` 等运行时事实。
5. 回归用例固化两点：改 `ai-agent.feedback.repeat-delegation` 后熔断文案随之变化；把 `dataset-specialist-code` 改掉后原编码不再享受取数链路。

### 7.3 明确留在代码里的内容（不是遗漏）

- **ReAct 协议**：`action` 枚举、`thought/finalAnswer` 字段、JSON Schema —— 模型与引擎的接口，不是业务口径。
- **安全与校验判定**：占位符正则、枚举/物理列存在性校验、可见数据集白名单、同参去重 —— 判定逻辑必须可测试、不可由提示词覆盖。
- **通用时间与文本启发式**：`今天/昨天/最近N天/本周` 的区间换算、数据集名称相似度分词 —— 跨业务复用的解析器；词表本身见 7.4。
- **产品文案**：确定性统计回答（如「共 N 条」「无法按…统计」）是面向用户的输出模板，属产品文案而非 Agent 提示词，后续如需多语言再抽消息目录。

### 7.4 仍未收敛项

- `DatasetQuestionParser` 的中文问句词表（意图/分组/人员维度）仍以代码常量维护；这些是跨业务通用词，当前保留在代码，若出现第二种语言需迁到资源文件。
- `extractUsernameFromTask` 的用户名识别仍依赖英文 token 正则 + 停用词表，属启发式解析。

---

## 8. 内容型配置版本化（ADV-244）

按 B9 结论，提示词、技能 SOP、工具说明、话术与消息不走 Properties 热更新，改为 **数据库版本化 + 发布/回滚/审计 + 读侧 TTL 缓存**。

1. **存储**：`ai_content_version`（通用内容表，生成列 + 唯一索引保证同编码最多一个 `PUBLISHED`）与 `ai_content_change_log`（发布/回滚/归档流水），Flyway `V30__20261206_content_versioning.sql`。字段口径见 [DICTIONARY.md](../../architecture/data/DICTIONARY.md)。
2. **读侧**：`ContentVersionService` 按 `(tenant_id, content_type, content_code)` 读取生效正文并缓存，TTL 由 `ai-agent.content-versioning.cache-ttl-seconds` 配置；归档生效版本后回退到 `application.yaml` 兜底配置，保证内容缺失不阻断链路。
3. **写侧**：管理接口保存草稿不改变生效版本，发布/回滚切换唯一生效版本，归档保留历史；审计原因由 `ai-agent.content-versioning.import-note` / `sync-note` 配置提供，不写死在代码。
4. **鉴权**：`/api/agent/contents/**` 在 `sys_permission` 登记 `api_path`（`agent:content:manage`），授权 SUPER_ADMIN / SYS_ADMIN / COCKPIT_USER；存量库执行 `ops/mysql/migration/20261206-agent-content-permission.sql`。
5. **验收证据**：列表/草稿/发布/详情/回滚/归档/审计/清缓存全链路 200；同一编码 `PUBLISHED` 重复数为 0；测试内容 `MESSAGE/codex-smoke` 验证后已归档。详见 [B12](./B12-content-versioning-20261206.md)。
