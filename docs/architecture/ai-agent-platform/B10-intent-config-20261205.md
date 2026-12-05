# B10：意图判定配置化（ADV-216）

> 状态：B10-1 / B10-2 / B10-3 已落地；B10-4 意图评测集见 `quality/agent-intent-eval/`。
> 本文只描述「配置形状与兜底行为」，业务口径的权威文本在 Nacos `ai-agent-service.yaml`。

## 1. 一句话结论

前置意图判定（`AgentQueryRewriteService`）里的问候语词表、系统提示词、用户提示词模板、模型别名全部搬进配置；Java 只保留通用编排形状（历史截断、JSON 清洗、降级顺序、兜底返回）。换模型、改口径、调词表都是一次配置变更。

## 2. 配置键

权威位置：Nacos `ai-agent-service.yaml`（dataId `ai-agent-service.yaml`）。
本地兜底：`api/ai-agent-service/src/main/resources/application.yaml`。

| 键 | 类型 | 默认值（本地兜底） | 说明 |
| --- | --- | --- | --- |
| `ai-agent.intent.quick-greetings` | `List<String>` | `[]` | 无历史单轮可直接短路为闲聊的问候语。**默认空集 = 完全走模型**；配置后仅作延迟优化，命中即返回 `CHITCHAT`、`confidence=0.95`、`shortCircuited=true`，不调用模型 |
| `ai-agent.intent.rewrite-model-aliases` | `List<String>` | `[intent-fast]` | 模型别名降级链，**按配置顺序**尝试；首个成功结果生效 |
| `ai-agent.intent.rewrite-system-prompt` | `String` | 见 `application.yaml` | 意图判定系统提示词，支持 `{threshold}` 占位符 |
| `ai-agent.intent.user-prompt-with-history-template` | `String` | 见 `application.yaml` | 有历史时的用户提示词模板，支持 `{history}` 与 `{question}` |
| `ai-agent.intent.user-prompt-without-history-template` | `String` | 见 `application.yaml` | 无历史时的用户提示词模板，支持 `{question}` |
| `ai-agent.rewrite-confidence-threshold` | `double` | `0.7` | 低于该值视为模糊，`parseResult` 会附加 `candidateOptions`；同时通过 `{threshold}` 注入系统提示词 |
| `ai-agent.rewrite-model-alias` | `String` | `""`（空） | **兼容键**。仅当 `intent.rewrite-model-aliases` 为空时才被读取；新配置请用降级链 |

`application.yaml` 里 `intent.rewrite-model-aliases[0]` 用 `${AI_AGENT_INTENT_MODEL_ALIAS:intent-fast}` 占位，允许用环境变量临时覆盖单个别名。

## 3. 执行顺序与兜底

```
rewrite(sessionId, recentMessages, userQuery)
  ├─ userQuery 为空 ─────────────────────────────► 返回空串 + AMBIGUOUS
  ├─ 无历史 且 命中 quick-greetings ─────────────► CHITCHAT (0.95, shortCircuited)
  ├─ resolveRewriteModelAliases() 为空 ──────────► 原问句 + AMBIGUOUS（告警，不阻断）
  └─ 按别名链依次调用 AiGatewayClient.chat
        ├─ 成功且非空 ──────────────────────────► parseResult
        ├─ 空响应 ──────────────────────────────► 记录 empty-response，试下一个
        └─ 抛异常 ──────────────────────────────► 记录异常，试下一个
  └─ 全部失败 ──────────────────────────────────► 原问句 + AMBIGUOUS（告警，不阻断）
```

关键点：

1. **不再有代码内置问候语集合**。`SIMPLE_GREETINGS` 已删除；`quick-greetings` 为空时，连「你好」也会进入模型判定。
2. **不再有代码内置中文系统提示词**。`application.yaml` / Nacos 未配置时，使用 `DEFAULT_REWRITE_SYSTEM_PROMPT`（英文、只描述输出契约与枚举语义，不含业务话术），并打一次告警。
3. **降级链不改变业务语义**。别名链只解决「模型不可用」，不改变判定口径；口径变化只改提示词。
4. **全失败不阻断主流程**。回退原始问句并标 `AMBIGUOUS`，由编排层按模糊意图继续处理（澄清或兜底），而不是抛 5xx。

## 4. 输出契约

线上调用与评测共用同一份 JSON Schema：`api/ai-agent-service/src/main/resources/agent/intent-rewrite-schema.json`。

```json
{
  "type": "object",
  "properties": {
    "rewrittenQuery": {"type": "string"},
    "domainIntent": {"type": "string", "enum": ["ADMIN_OPS", "KB_QA", "MONITOR_TRIAGE", "CHITCHAT", "AMBIGUOUS"]},
    "confidence": {"type": "number"},
    "ambiguous": {"type": "boolean"},
    "candidateOptions": {"type": "array", "items": {"type": "string"}}
  },
  "required": ["rewrittenQuery", "domainIntent", "confidence", "ambiguous"]
}
```

改契约只改这一份资源；评测脚本按同一路径读取，避免线上/评测两套 schema 漂移。

## 5. Nacos 同步（需在环境可用时执行）

本次整改时本机 Nacos（`localhost:8848`）未启动，**未能直接验证 Nacos 侧配置**。以下片段为待推送内容，与 `application.yaml` 保持一致；推送后以 Nacos 为权威。

```yaml
ai-agent:
  rewrite-confidence-threshold: 0.7
  intent:
    quick-greetings: []
    rewrite-model-aliases:
      - intent-fast
    rewrite-system-prompt: |
      <与 application.yaml 中 ai-agent.intent.rewrite-system-prompt 完全一致>
    user-prompt-with-history-template: |
      <与 application.yaml 中 ai-agent.intent.user-prompt-with-history-template 完全一致>
    user-prompt-without-history-template: |
      <与 application.yaml 中 ai-agent.intent.user-prompt-without-history-template 完全一致>
```

校验方式：服务启动后访问 `/actuator/env`（或 Nacos 控制台）确认 `ai-agent.intent.*` 实际生效值来自 Nacos；把 Nacos 中某一项改成一个可识别值（如 `quick-greetings: [你好]`）观察行为变化，再改回。

## 6. 验收证据（ADV-216）

| 项 | 结果 |
| --- | --- |
| `mvn -o -pl api/ai-agent-service -am test -q` | 通过（含 `AgentQueryRewriteServiceTest` 11 例、`AiAgentPropertiesBindingTest` 3 例） |
| 中文字面量台账 | 候选 293 条，本次减少 11 条（寒暄词白名单移除） |
| GitNexus impact `AgentQueryRewriteService` | `LOW`（索引落后 HEAD 6 个提交，结论仅作参考） |

## 7. 明确不做

- 不更换具体模型：换模型属独立技术选型，本批只提供「换得起」的配置位与评测手段（B10-4）。
- 不引入新的推理框架或本地模型。
- 不改变 `AiGatewayClient` 的调用协议与超时语义。
