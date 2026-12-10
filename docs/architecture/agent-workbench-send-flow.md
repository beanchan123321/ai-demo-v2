# `/agent/workbench` 发送执行全链路架构与代码溯源文档

> **文档口径**：本文档严格基于当前仓库真实源码梳理，覆盖用户在 `http://localhost:3000/agent/workbench` 输入内容并点击「发送执行」后的端到端全链路。所有路径、类名、方法名、SSE 事件与分支条件均已逐行核实。
> **Draw.io 泳道流程图**：[agent-workbench-send-flow.drawio](../diagrams/agent-workbench-send-flow.drawio)

---

## 1. 端到端全景流程图（Mermaid `flowchart TD` · 逐点细化版）

```mermaid
flowchart TD
    %% ==================== 1. 前端交互与请求加密层 ====================
    subgraph FE["1. 前端交互层 (Vue 3 · AgentWorkbench.vue & agent/index.js)"]
        FE_EVT["触发入口: 点击「发送执行」或 @keydown.enter.exact.prevent\nAgentWorkbench.vue#handleSend"]
        FE_TRIM["trim() 去首尾空格并清空 promptInput.value"]
        FE_VAL{"q 非空 且 selectedAgentId 已选?"}
        FE_RET["直接 return 拦截空发送"]
        FE_STRM{"streaming.value === true?"}
        FE_SUPP_PUSH["supplements.push({id, text: q, status: 'QUEUED_SUPPLEMENT'})"]
        FE_SUPP_REQ["streamAgentRun({agentId, message: q, sessionId},\n{signal: abortController?.signal, onEvent: noop})"]
        FE_OPT["乐观重置状态:\ncurrentQuestion=q, answerText='', liveSteps=[]\npendingApproval=null, evidenceData=null, responseType='ANSWER'\nrunMeta.status='RUNNING', streaming=true\nabortController = new AbortController()"]
        FE_TOK["getToken() 读取 JWT -> Authorization: Bearer"]
        FE_SM4_CHK{"VITE_SM4_REQUEST_ENCRYPT !== 'false'?"}
        FE_SM4_ENC["encryptRequestConfig (sm4.js):\n16B 随机 ivHex + SM4-CBC/PKCS7 + HMAC-SM3\nBase64 编码, Content-Type: text/plain\nHeader: X-Encrypt-Type: SM4+BASE64"]
        FE_PLAIN["明文 JSON Body, Content-Type: application/json"]
        FE_FETCH["fetch('POST /api/agent/runs/stream', {headers, body, signal})"]
    end

    %% ==================== 2. 代理与网关层 ====================
    subgraph GW["2. 代理与网关层 (Vite / Nginx / admin-gateway)"]
        GW_PROXY["开发: shell/vite.config.js (/api -> 127.0.0.1:18081)\n生产: ops/nginx/web.conf (/api/ -> admin-gateway:8080, 120s超时)"]
        GW_F0["Order=HIGHEST: GatewayMarkerFilter\n注入网关内部来源标记"]
        GW_F0_DEC["Order=HIGHEST: Sm4DecryptFilter\n校验 X-Encrypt-Type (SM4/SM4+BASE64)\n强制加密缺头返 400; 限 10MB 解密并验 HMAC-SM3"]
        GW_F1["Order=+1: HttpMethodWhitelistFilter\n校验 HTTP Method 白名单 (放行 POST)"]
        GW_F2["Order=+2: SecurityCheckFilter\n1) checkCsrf (Origin/Referer 同源)\n2) checkQueryXss & checkHeaderXss\n3) BodyXssChecker 扫描请求体"]
        GW_F3_PATH["Order=+3: AuthFilter#decodePath & isSuspiciousPath\n路径解码规范化防御 (防 %2e%2e 绕过, 非法返 400)"]
        GW_F3_STRIP["stripForgedIdentityHeaders\n无条件剥离 X-User-Id / X-Tenant-Id / X-Acl-Roles 等 9 个伪造头"]
        GW_F3_AUTH["提取 Bearer Token (缺/空返 401)\ncallAuthCheckWithFallback -> POST lb://admin-auth/api/auth/check\n(超时/异常返 503)"]
        GW_F3_SIGN["resolveAuthOutcome (fail-closed: code==200 && userId!=null)\nattachIdentityHeaders 回写 X-User-Id / X-Operator-Id /\nX-Tenant-Id / X-Acl-Roles / X-User-Ts / X-User-Sig / X-Tenant-Sig"]
        GW_F4["Order=+4: GlobalLogFilter (doFinally 投递 RocketMQ access-audit-log)\nSm4ResponseEncryptFilter (识别 text/event-stream 跳过加密)"]
        GW_SCG["SCG 路由 ai-agent-service:\nPath=/api/agent/** -> lb://ai-agent-service"]
    end

    %% ==================== 3. 后端入口与会话状态机 ====================
    subgraph BE_IN["3. 后端入口与 PendingAction 状态机 (ai-agent-service)"]
        BE_CTRL["AgentRunController#stream\n@PostMapping('/api/agent/runs/stream', TEXT_EVENT_STREAM)"]
        BE_CTX["TenantContext.require() + agentMapper.findById\n(不存在或未启用抛 404)"]
        BE_SESS["resolveSessionId: req.sessionId 或 tenantId:userId:agentId"]
        BE_RUN_CHK{"interruptManager.isRunning(sessionId)?"}
        BE_SUPP_Q["pushSupplement(sessionId, message)\n返回 10s SseEmitter: meta + done(QUEUED_SUPPLEMENT)"]
        BE_INSERT["生成 runId(Snowflake) + traceId(UUID)\nrunMapper.insertRun(status='RUNNING')\n创建 SseEmitter(180s), markRunning(sessionId)\nCompletableFuture.runAsync -> executeTurnInternal"]
        BE_PA_CHK{"PendingActionStore.get(effectiveSession)\n存在挂起动作?"}
        BE_PA_CAN{"isCancelReply(msg)?"}
        BE_PA_CAN_DO["delete pending -> completeImmediateTurn('已取消')"]
        BE_PA_CONF{"Type==CONFIRM && isConfirmReply(msg)?"}
        BE_PA_CONF_DO["delete pending -> executeConfirmedAction\n(委派 targetAgent 或重入主循环)"]
        BE_PA_CLAR{"Type==CLARIFY?"}
        BE_PA_OTHER{"isClarifyOtherReply(msg)?"}
        BE_PA_OTHER_DO["delete pending -> completeImmediateTurn(补充提示)"]
        BE_PA_MATCH["matchClarifyCandidate 命中候选 -> 重写 userMessage\n(未命中视为切换新话题 -> delete old pending)"]
    end

    %% ==================== 4. 编排路由层 (Rewrite / DAG / PreRoute / ReAct) ====================
    subgraph ORCH["4. 编排路由层 (AgentOrchestratorService)"]
        OR_RW_CHK{"ROLE_SUPERVISOR?"}
        OR_RW["loadRecentConversationLines (近 5 轮 COMPLETED)\nAgentQueryRewriteService#rewrite:\n1) isQuickGreeting 快捷短路\n2) rewrite-model-aliases 链调 AiGatewayClient#chat\n3) 全挂降级回退原 query"]
        OR_RW_AMB{"ambiguous ||\nconfidence < threshold?"}
        OR_RW_CLR["triggerRewriteClarify:\n生成 2+1 选项并保存 PendingAction(CLARIFY)\nupdateRun(COMPLETED) + meta + token + done(CLARIFY)"]
        OR_DAG_CHK{"dag.enabled && SUPERVISOR\n&& !skipOntologyTools?"}
        OR_DET_CHK{"stepNo==0 && SUPERVISOR?\ntryDeterministicDatasetRoute"}
        OR_DET_HIT["DatasetQuestionParser.analyze 命中字段解释/按人拆解\n直接 handleDelegateStep 委派数仓专家"]
        OR_LOOP["runLoopSteps: 检查 cancelFlag / totalTokens>=budget / stepNo>=maxSteps\n命中则 finishAborted"]
        OR_ITER["executeSingleIteration:\nresolvePermittedTools + resolveStepModel\n(Step1 Supervisor 用 routerModelAlias)\nAiGatewayClient#chat(REACT_JSON_SCHEMA)"]
        OR_THOUGHT["thought 非空 -> sendEvent('thinking')"]
        OR_ACT{"解析决策 action"}
        OR_SKILL["LOAD_SKILL -> handleLoadSkillStep:\n解锁 Skill 绑定工具, 注入 SOP\nsendEvent('skill_loaded') + persistStep + saveCheckpoint"]
        OR_DEL["DELEGATE / shouldRouteToolCallAsDelegate:\nDELEGATION_REPEAT_LIMIT(2) 防重 -> sendEvent('tool_call')\n-> runSubSpecialistDetailed -> sendEvent('tool_result')\n若 authoritative -> finishWithDirectAnswer"]
        OR_TOOL_CHK{"CALL_TOOL:\nREPEAT_LOOP_LIMIT(2)?"}
        OR_TOOL_BATCH{"batchCalls>1 且全 READ?"}
        OR_TOOL_PAR["executeReadToolsConcurrently (虚拟线程并发)"]
        OR_TOOL_PERM{"tool!=null 且非\nisSupervisorBlockedTool?"}
        OR_TOOL_WRITE{"riskLevel == WRITE?"}
        OR_PAUSE["pauseForApproval:\npersistStep(PENDING) + updateRun(WAITING_APPROVAL, checkpoint)\nsendEvent('approval_required') + done(WAITING_APPROVAL)"]
        OR_TOOL_READ["sendEvent('tool_call') -> PlatformToolExecutor#executeWithOutcome\n-> sendEvent('tool_result') + persistStep"]
        OR_POST_SUPP["injectSupplementsIfAny('POST_TOOL') + saveCheckpoint"]
        OR_PRE_SUPP{"FINAL_ANSWER / ASK_USER:\ninterruptRerunCount<3 且有补充?"}
        OR_PRE_APP["injectSupplementsIfAny('PRE_FINAL')\nsendEvent('supplement_applied') -> 继续下轮循环"]
        OR_FINAL["handleFinalAnswerStep:\nresolveInterruptOutcome (处理 CLARIFY / CONFIRM_REQUIRED)\npersistStep(FINAL) + updateRun(COMPLETED)\nemitTokens (24字/片 token.delta) + sendEvent('done')"]
    end

    %% ==================== 5. 外部执行引擎层 ====================
    subgraph EXEC["5. 外部执行引擎层 (AI Gateway / DAG / KB / DW / Ontology)"]
        EX_AIGW["ai-gateway-service (AiInvokeService#chatCompletion):\n1) checkTenantQuota 配额检查\n2) GuardrailService#checkInput 输入护栏\n3) DynamicModelFactory -> Spring AI ChatModel\n4) sanitize 输出脱敏 + recordTokenUsage + UsageLogService"]
        EX_DAG_PLAN["DagPlanner#plan:\n加载 dw dataset-catalog + ontology classes/catalog\n调 AiGatewayClient('agent-dag-planner') -> DagPlanValidator"]
        EX_DAG_RUN["DagExecutor (按拓扑层虚拟线程并发, 单节点超时 15s):\n- KbNodeExecutor (ENTITY_RECALL_MODE / QA_MODE)\n- DwNodeExecutor (entity-query / preview-objects)"]
        EX_DAG_SYN["SynthesizerService#synthesize:\nEvidenceAligner 对齐 + AiGatewayClient('agent-dag-synthesizer')\n-> sendEvent('evidence') + token(delta) + done"]
        EX_KB["kb-service (KbRetrievalService#retrieve):\n1) IntentFunnelService (CHITCHAT 短路)\n2) OrgScopeService + KbSemanticCacheService\n3) Tier1 并发: ES kb_wiki_idx + Neo4j 1-2跳 (Wiki高分短路)\n4) Tier2 并发: ES BM25 + Milvus 向量 (实体过滤零命中降级)\n5) RRF 融合 + 现行文档过滤 + Ontology 加权\n6) 按需 Rerank (低分拒答记 Gap) + MMR + 首尾重排 + 窗口合并"]
        EX_DW["data-warehouse:\n/internal/ontology/entity-query & preview-objects\nALIAS_RESOLVE 反查主键 -> DorisReadOnlyJdbcClient 参数化查 Doris"]
        EX_TOOL["PlatformToolExecutor#executeWithOutcome:\nToolResponseCache 命中判断 -> MCP(McpSyncService) 或 REST\n(透传 X-User-Id/X-User-Sig/X-Internal-Token)\n-> ToolResultTrimmer 4KB 裁剪 (异常降级 UNAVAILABLE)"]
        EX_ONT["ontology-service (OntologyHubController):\n/actions/{code}/dispatch | dry-run | approval"]
    end

    %% ==================== 6. SSE 回传与前端渲染层 ====================
    subgraph SSE["6. SSE 流式回传与前端渲染收尾层"]
        SSE_READ["streamAgentRun:\nReadableStream.getReader() + TextDecoder('utf-8')\n按行解析 event: / data: -> JSON.parse -> onEvent"]
        SSE_META["event: meta -> activeRunId = data.runId"]
        SSE_SUPP["event: supplement_applied -> markQueuedSupplementsApplied()"]
        SSE_STEP["event: thinking / skill_loaded / tool_call / tool_result\n-> formatLiveEvent -> liveSteps.push()"]
        SSE_EVID["event: evidence -> evidenceData = data (渲染双路溯源卡片)"]
        SSE_APPR["event: approval_required -> pendingApproval = data\n用户点批准 -> handleApprove -> POST /api/agent/runs/approve\n-> 同步跑完剩余循环 -> getAgentRunSteps 刷新 liveSteps"]
        SSE_TOK["event: token -> answerText += data?.delta ?? data?.text ?? ''\n-> unwrapAgentAnswer 解包 ReAct JSON -> renderSafeMarkdown (防XSS)"]
        SSE_DONE["event: done -> runMeta = data\nnormalizeResponseType -> 渲染 CLARIFY / CONFIRM_REQUIRED 卡片"]
        SSE_ERR["event: error / catch(非AbortError) -> notifyError"]
        SSE_FIN["finally -> streaming=false, abortController=null, loadRuns()\n(手动停止: handleStop -> POST /cancel + abortController.abort())"]
    end

    %% ==================== 连线 ====================
    FE_EVT --> FE_TRIM --> FE_VAL
    FE_VAL -- 否 --> FE_RET
    FE_VAL -- 是 --> FE_STRM
    FE_STRM -- 是 --> FE_SUPP_PUSH --> FE_SUPP_REQ --> FE_TOK
    FE_STRM -- 否 --> FE_OPT --> FE_TOK
    FE_TOK --> FE_SM4_CHK
    FE_SM4_CHK -- 是 --> FE_SM4_ENC --> FE_FETCH
    FE_SM4_CHK -- 否 --> FE_PLAIN --> FE_FETCH

    FE_FETCH --> GW_PROXY --> GW_F0 --> GW_F0_DEC --> GW_F1 --> GW_F2 --> GW_F3_PATH --> GW_F3_STRIP --> GW_F3_AUTH --> GW_F3_SIGN --> GW_F4 --> GW_SCG --> BE_CTRL

    BE_CTRL --> BE_CTX --> BE_SESS --> BE_RUN_CHK
    BE_RUN_CHK -- 是 --> BE_SUPP_Q --> SSE_READ
    BE_RUN_CHK -- 否 --> BE_INSERT --> BE_PA_CHK

    BE_PA_CHK -- 否 --> OR_RW_CHK
    BE_PA_CHK -- 是 --> BE_PA_CAN
    BE_PA_CAN -- 是 --> BE_PA_CAN_DO --> SSE_READ
    BE_PA_CAN -- 否 --> BE_PA_CONF
    BE_PA_CONF -- 是 --> BE_PA_CONF_DO --> SSE_READ
    BE_PA_CONF -- 否 --> BE_PA_CLAR
    BE_PA_CLAR -- 是 --> BE_PA_OTHER
    BE_PA_CLAR -- 否(新话题) --> OR_RW_CHK
    BE_PA_OTHER -- 是 --> BE_PA_OTHER_DO --> SSE_READ
    BE_PA_OTHER -- 否 --> BE_PA_MATCH --> OR_DAG_CHK

    OR_RW_CHK -- 否 --> OR_DAG_CHK
    OR_RW_CHK -- 是 --> OR_RW --> OR_RW_AMB
    OR_RW_AMB -- 是 --> OR_RW_CLR --> SSE_READ
    OR_RW_AMB -- 否 --> OR_DAG_CHK

    OR_DAG_CHK -- 是 --> EX_DAG_PLAN
    EX_DAG_PLAN -- 命中 PARALLEL/CHAINED --> EX_DAG_RUN
    EX_DAG_RUN -- 有证据 --> EX_DAG_SYN --> SSE_READ
    EX_DAG_PLAN -- NONE/失败 --> OR_DET_CHK
    EX_DAG_RUN -- 无证据回退 --> OR_DET_CHK
    OR_DAG_CHK -- 否 --> OR_DET_CHK

    OR_DET_CHK -- 命中 --> OR_DET_HIT --> EX_TOOL
    OR_DET_CHK -- 未命中 --> OR_LOOP

    OR_LOOP -- 继续 --> OR_ITER <--> EX_AIGW
    OR_ITER --> OR_THOUGHT --> OR_ACT
    OR_ACT -- LOAD_SKILL --> OR_SKILL --> OR_LOOP
    OR_ACT -- DELEGATE --> OR_DEL --> EX_TOOL
    OR_DEL -- authoritative --> SSE_READ
    OR_ACT -- CALL_TOOL --> OR_TOOL_CHK
    OR_TOOL_CHK -- 未超限 --> OR_TOOL_BATCH
    OR_TOOL_BATCH -- 是 --> OR_TOOL_PAR --> EX_TOOL
    OR_TOOL_BATCH -- 否 --> OR_TOOL_PERM
    OR_TOOL_PERM -- 是 --> OR_TOOL_WRITE
    OR_TOOL_PERM -- 否(拒绝) --> OR_POST_SUPP
    OR_TOOL_WRITE -- 是 --> OR_PAUSE --> SSE_READ
    OR_TOOL_WRITE -- 否 --> OR_TOOL_READ --> EX_TOOL
    EX_TOOL --> OR_POST_SUPP --> OR_LOOP

    OR_ACT -- FINAL_ANSWER/ASK_USER --> OR_PRE_SUPP
    OR_PRE_SUPP -- 是 --> OR_PRE_APP --> OR_LOOP
    OR_PRE_SUPP -- 否 --> OR_FINAL --> SSE_READ

    EX_DAG_RUN -.-> EX_KB
    EX_DAG_RUN -.-> EX_DW
    EX_TOOL -.-> EX_KB
    EX_TOOL -.-> EX_DW
    EX_TOOL -.-> EX_ONT

    SSE_READ --> SSE_META & SSE_SUPP & SSE_STEP & SSE_EVID & SSE_APPR & SSE_TOK & SSE_DONE & SSE_ERR
    SSE_META & SSE_SUPP & SSE_STEP & SSE_EVID & SSE_APPR & SSE_TOK & SSE_DONE & SSE_ERR --> SSE_FIN
```

---

## 2. 核心时序图（Mermaid `sequenceDiagram`）

```mermaid
sequenceDiagram
    autonumber
    actor User as 用户
    participant UI as AgentWorkbench.vue
    participant API as agent/index.js (SM4+Fetch)
    participant GW as admin-gateway
    participant Auth as admin-auth
    participant Orch as AgentOrchestratorService
    participant AIGW as ai-gateway-service
    participant Engine as 外部引擎 (KB/DW/Ontology/LLM)

    User->>UI: 输入问题并点击「发送执行」
    UI->>UI: handleSend() 校验非空与 selectedAgentId
    alt streaming === true (生成期间补充)
        UI->>API: streamAgentRun({agentId, message, sessionId})
        API->>GW: POST /api/agent/runs/stream (SM4+BASE64)
        GW->>Orch: 转发解密后请求
        Orch->>Orch: interruptManager.pushSupplement()
        Orch-->>UI: SSE meta + done(QUEUED_SUPPLEMENT)
    else 正常新轮次
        UI->>UI: 乐观更新 currentQuestion, streaming=true, new AbortController()
        UI->>API: streamAgentRun(payload, {onEvent, signal})
        API->>GW: POST /api/agent/runs/stream (Bearer + SM4+BASE64)
        GW->>GW: Sm4DecryptFilter -> SecurityCheckFilter
        GW->>Auth: POST lb://admin-auth/api/auth/check
        Auth-->>GW: 200 {userId, username, roleCodes}
        GW->>Orch: 转发并注入签名头 X-User-Id / X-User-Sig / X-Tenant-Id
        Orch->>Orch: insertRun(RUNNING) & 启动 CompletableFuture
        Orch-->>UI: SSE event: meta {runId, traceId, agentCode}

        opt Supervisor 前置问题重写
            Orch->>AIGW: POST /internal/ai/v1/chat/completions (rewrite)
            AIGW->>Engine: 配额 + 护栏 + LLM 推理
            Engine-->>AIGW: QueryRewriteResult JSON
            AIGW-->>Orch: 返回改写与歧义判定
        end

        opt DAG 双路融合 (dag.enabled=true)
            Orch->>AIGW: DagPlanner 请求规划
            Orch->>Engine: 并发执行 KB(Milvus+ES+Wiki) & DW(Doris)
            Orch->>AIGW: SynthesizerService 汇总证据
            Orch-->>UI: SSE evidence + token(text) + done
        end

        loop ReAct 主循环 (stepNo <= maxSteps)
            Orch->>AIGW: POST /internal/ai/v1/chat/completions (REACT_JSON_SCHEMA)
            AIGW->>Engine: 配额 -> 护栏 -> LLM
            Engine-->>AIGW: {thought, action, ...}
            AIGW-->>Orch: ChatResult
            Orch-->>UI: SSE event: thinking {stepNo, thought}

            alt action = LOAD_SKILL
                Orch-->>UI: SSE event: skill_loaded {skillCode, unlockedTools}
            else action = DELEGATE / CALL_TOOL (READ)
                Orch-->>UI: SSE event: tool_call {toolCode, args}
                Orch->>Engine: PlatformToolExecutor (KB/DW/Ontology/MCP)
                Engine-->>Orch: 执行结果 (4KB 裁剪)
                Orch-->>UI: SSE event: tool_result {toolCode, summary}
            else action = CALL_TOOL (WRITE 高危)
                Orch->>Orch: 保存 WAITING_APPROVAL + Checkpoint
                Orch-->>UI: SSE approval_required + done(WAITING_APPROVAL)
            else action = FINAL_ANSWER / ASK_USER
                Orch->>Orch: 更新 COMPLETED + PendingAction(CLARIFY/CONFIRM)
                Orch-->>UI: SSE token {delta} (每 24 字符切片)
                Orch-->>UI: SSE done {runId, status, responseType, actionPayload}
            end
        end

        UI->>UI: streaming=false, 刷新 loadRuns()
    end
```

---

## 3. 节点-代码溯源对照表

| 层级 | 节点名称 | 精确文件路径与类/方法名 | 关键入参 / 出参 / SSE 事件 | 关键分支条件与兜底逻辑 |
| --- | --- | --- | --- | --- |
| **前端** | 路由注册 | `web/apps/agent/src/routes.js` | `path: 'agent/workbench'`, `perm: 'agent:run:view'` | 微前端独立端口 `3008`，由 `shell` 经 `/micro/agent` 代理加载 |
| **前端** | 发送入口与校验 | `web/apps/agent/src/pages/AgentWorkbench.vue#handleSend` (L648-653) | 入参：输入框 `promptInput.value` | `q = promptInput.value.trim()`；`!q \|\| !selectedAgentId.value` 直接 `return` |
| **前端** | 补充/乐观更新 | `web/apps/agent/src/pages/AgentWorkbench.vue#sendMessageText` (L571-646) | `supplements`, `currentQuestion`, `abortController` | `streaming.value === true` 时推入 `QUEUED_SUPPLEMENT` 并发起无信号 POST；否则重置状态并启动流 |
| **前端** | 澄清/确认卡片回传 | `AgentWorkbench.vue#handleClarifySelect` (L655), `handleConfirmDecision` (L669) | `opt.label` 或 `confirmReplyToken` / `cancelReplyToken` | `CLARIFY` 选 `OTHER` 仅聚焦输入框；选候选项或确认卡按钮则调用 `sendMessageText` |
| **前端** | HTTP/SSE 发起与加密 | `web/packages/shared/src/api/agent/index.js#streamAgentRun` (L60-112)<br>`web/packages/shared/src/utils/sm4.js#encryptRequestConfig` (L136-159) | `POST /api/agent/runs/stream`<br>Headers: `Authorization`, `X-Encrypt-Type: SM4+BASE64`<br>Body: `{agentId, message, sessionId}` | `VITE_SM4_REQUEST_ENCRYPT !== 'false'` 时将 JSON Body 转为 `SM4-CBC/PKCS7 + HMAC-SM3` Base64 文本，`Content-Type: text/plain` |
| **代理** | Vite / Nginx 转发 | `web/apps/shell/vite.config.js` (L45)<br>`ops/nginx/web.conf` (L30-38) | `/api` -> `http://127.0.0.1:18081` (开发)<br>`/api/` -> `admin-gateway:8080` (生产) | Nginx `proxy_read_timeout 120s`，`proxy_http_version 1.1` |
| **网关** | SM4 请求解密 | `gateway/admin-gateway/.../filter/Sm4DecryptFilter.java#filter` (L68) | `X-Encrypt-Type: SM4` / `SM4+BASE64` | Order=`HIGHEST_PRECEDENCE`；强制加密开启且无头时返回 400；上限 10MB |
| **网关** | 安全与 XSS 校验 | `gateway/admin-gateway/.../filter/SecurityCheckFilter.java#filter` (L74) | `Origin/Referer`, Query, Header, Body | Order=`HIGHEST_PRECEDENCE + 2`；拦截 CSRF 与 XSS 模式 |
| **网关** | 鉴权与身份签名 | `gateway/admin-gateway/.../filter/AuthFilter.java#filter` (L118) | `Authorization: Bearer <token>` -> 调 `lb://admin-auth/api/auth/check` | Order=`HIGHEST_PRECEDENCE + 3`；剥离伪造头，fail-closed；回写 `X-User-Id`、`X-Tenant-Id`、`X-Acl-Roles`、`X-User-Sig`、`X-Tenant-Sig` |
| **网关** | 路由与日志/响应加密 | `gateway/admin-gateway/src/main/resources/application.yaml` (L62)<br>`GlobalLogFilter.java`, `Sm4ResponseEncryptFilter.java` | `Path=/api/agent/**` -> `lb://ai-agent-service` | `GlobalLogFilter` (+4) 异步发 RocketMQ `access-audit-log`；`Sm4ResponseEncryptFilter` (+4) 明确跳过 `text/event-stream` |
| **后端** | SSE 入口与运行登记 | `api/ai-agent-service/.../controller/AgentRunController.java#stream` (L35)<br>`AgentOrchestratorService.java#streamRun` (L340-402) | 入参：`RunStreamReq(agentId, message, kbId, sessionId)`<br>出参：`SseEmitter(180_000L)` | 运行中会话走 `pushSupplement` 并返回 `QUEUED_SUPPLEMENT`；否则落库 `ai_agent_run(RUNNING)` 并异步 `executeTurn` |
| **编排** | PendingAction FSM | `AgentOrchestratorService.java#executeTurnInternal` (L424-463) | `PendingActionStore.get(effectiveSession)` | `CANCEL` 立即结束；`CONFIRM` 调 `executeConfirmedAction`；`CLARIFY` 匹配候选重写 `userMessage`；新话题清除旧挂起 |
| **编排** | 问题重写与歧义澄清 | `AgentQueryRewriteService.java#rewrite` (L57)<br>`AgentOrchestratorService.java#triggerRewriteClarify` (L515) | 最近 5 轮 `COMPLETED` 历史 + `rawQuery` -> `QueryRewriteResult` | 仅 `SUPERVISOR` 触发；`ambiguous \|\| confidence < threshold` 保存 `PendingAction(CLARIFY)` 并推 2+1 澄清卡；模型全挂降级回退原 query |
| **编排** | DAG 双路融合 (可选) | `DagOrchestrationFacade.java#tryExecute` (L35)<br>`DagPlanner.java#plan` (L36)<br>`KbNodeExecutor.java`, `DwNodeExecutor.java`, `SynthesizerService.java` | 输出 SSE: `meta`, `evidence`, `token(delta)`, `done` | 仅 `dag.enabled && SUPERVISOR && !skipOntologyTools`；`route=NONE` 或无证据时回退 ReAct 主循环 |
| **编排** | 确定性数据集预路由 | `AgentOrchestratorService.java#tryDeterministicDatasetRoute` (L903-961) | `DatasetQuestionParser.analyze(question)` | 字段解释 / 按人拆解直接委派 `datasetSpecialistCode`，不经模型首步路由 |
| **编排** | ReAct 主循环 | `AgentOrchestratorService.java#runLoopSteps` (L872)<br>`executeSingleIteration` (L963-1018) | `AiGatewayClient#chat` (`REACT_JSON_SCHEMA`)<br>SSE: `thinking` | 检查 `cancelFlag`、`tokenBudget`、`maxSteps<=20`；按 `LOAD_SKILL` / `DELEGATE` / `CALL_TOOL` / `FINAL_ANSWER` 分发 |
| **编排** | 工具调用与高危审批 | `AgentOrchestratorService.java#handleCallToolStep` (L1169)<br>`pauseForApproval` (L1222)<br>`PlatformToolExecutor.java#executeWithOutcome` (L69) | SSE: `tool_call`, `tool_result`, `approval_required`, `done(WAITING_APPROVAL)` | `REPEAT_LOOP_LIMIT=2`；多 `READ` 工具虚拟线程并发；`WRITE` 风险挂起等 `/approve`；异常降级 `{"status":"UNAVAILABLE"}` |
| **AI 网关** | 模型推理与护栏审计 | `api/ai-gateway-service/.../service/AiInvokeService.java#chatCompletion` (L125+) | `/internal/ai/v1/chat/completions` | 租户配额检查 -> `GuardrailService#checkInput` -> `DynamicModelFactory` -> Spring AI 调用 -> 脱敏 & `UsageLogService#recordAsync` |
| **引擎** | KB 混合检索 | `api/kb-service/.../pipeline/KbRetrievalService.java#retrieve` (L138-296) | `/api/kb/retrieval/debug` & `/internal/kb/entity-recall` | `IntentFunnelService` -> `OrgScope` + `KbSemanticCacheService` -> Tier1(Wiki+Neo4j)短路 -> Tier2(并发 ES BM25 + Milvus) -> RRF -> Rerank(低分拒答记 Gap) -> MMR + 窗口合并 |
| **引擎** | 数仓 Doris 查询 | `api/data-warehouse/.../controller/InternalEntityQueryController.java#entityQuery`<br>`InternalOntologyController.java` | `/internal/ontology/entity-query` & `preview-objects` | 参数化查询 `DorisReadOnlyJdbcClient`（Apache Doris），支持别名反查主键与批量分批 |
| **引擎** | 本体动作分派 | `api/ontology-service/.../controller/OntologyHubController.java` (L224-240) | `/actions/{actionCode}/dispatch` 等 | 经 `PlatformToolExecutor` 带签名与 `X-Idempotency-Key` 调度 |
| **渲染** | SSE 解析与收尾 | `AgentWorkbench.vue#onEvent` (L611-634)<br>`workbenchFormatter.js#formatLiveEvent`, `unwrapAgentAnswer`, `renderSafeMarkdown` | 消费 `meta`, `supplement_applied`, `thinking`, `skill_loaded`, `tool_call`, `tool_result`, `approval_required`, `token(delta)`, `done`, `error` | `finally` 中置 `streaming=false`、`abortController=null` 并调用 `loadRuns()` 刷新历史 |

---

## 4. 现状核查与修复状态

经逐行比对前后端源码，已完成修复与仍需保留的现状边界如下：

1. **DAG 双路融合 SSE 契约与工作台渲染（已修复 · ADV-252 / ADV-253）**：
   - `DagOrchestrationFacade.java` (L71) 已将 `token` 事件载荷键名统一为 `delta`（`Map.of("delta", answer.text())`），与 `AgentOrchestratorService#emitTokens` 保持一致。
   - `AgentWorkbench.vue` 已兼容读取 `data?.delta ?? data?.text ?? ''`，并新增 `evidence` 事件监听与「双路溯源与证据对齐」卡片展示 `mode`、`aligned` 统计及 `citations` 角标。
2. **高危工具人工审批恢复步骤同步（已修复 · ADV-253）**：
   - `POST /api/agent/runs/approve` 仍为同步接口（后端 `approveRun` 以 `emitter = null` 跑完剩余循环返回 `AiAgentRun`），`AgentWorkbench.vue#handleApprove` 已补充在审批返回后调用 `getAgentRunSteps(approvedRunId)` 刷新 `liveSteps`，避免轨迹步骤停留在审批前。
3. **补充发送中止与断线重连事件补全（已修复 · ADV-253）**：
   - `AgentWorkbench.vue#sendMessageText` 在 `streaming === true` 补充发送分支已传入 `signal: abortController?.signal` 并静默忽略 `AbortError`。
   - `AgentWorkbench.vue#handleReconnect` 已补全 `supplement_applied`、`evidence`、`error` 事件及 `done` 中的 `responseType`/`actionPayload` 恢复。
4. **工作台无 BI 图表渲染组件（设计边界）**：
   - 当前 `ai-agent-service` 不直接下发 ECharts/BI 图表配置，BI 可视化由独立微应用 `web/apps/data-bi` 承担；`AgentWorkbench.vue` 正文区仅通过 `workbenchFormatter.js#renderSafeMarkdown` 渲染 Markdown。
