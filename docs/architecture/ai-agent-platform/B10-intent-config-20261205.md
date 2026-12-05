# B10：意图判定配置化（ADV-216）

> 状态：B10-1 / B10-2 / B10-3 / B10-4 全部落地；意图评测命令见 `quality/agent-intent-eval/`。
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

## 5. Nacos 同步（已完成）

本机 Nacos 实际入口是容器映射的 `http://localhost:18848`（`8848` 未映射），通过 `/nacos/v1/auth/login` + `/nacos/v1/cs/configs` 推送。

| 项 | 结果 |
| --- | --- |
| 推送前备份 | `.tmp/nacos-ai-agent-service.backup.yaml`（12,617 字节） |
| 推送内容 | 在既有 `ai-agent:` 块末尾追加 `rewrite-confidence-threshold` 与 `intent.*`，其余键原样保留 |
| 回读校验 | PyYAML 解析 `['rocketmq','ai-agent']`，`ai-agent.intent` 五个键齐全，`rewrite-model-aliases=['intent-fast']`，`threshold=0.7` |
| 生效验证 | 重建并重启 `ai-v2-ai-agent-service` 后，意图评测按 `intent-fast` 真实调用模型（此前空别名链会在 0.3s 内全量回退，可直接区分） |

注意：`AiAgentProperties` 是普通 `@Component`，Nacos 变更**需要重启服务**才生效；若后续需要热更新，再加 `@RefreshScope` 或改用配置监听。

## 6. 意图评测（B10-4）

命令与用例见 `quality/agent-intent-eval/`。评测走线上同一个 `AgentQueryRewriteService`，因此「线上行为」与「评测结果」同源。

| 轮次 | 结果 | 说明 |
| --- | --- | --- |
| 第 1 轮（原始提示词） | 20/21，95.24% | `coref-02`「它现在恢复了吗」未把指代替换为「数据同步」 |
| 第 2 轮（补指代消解规则） | 20/21，95.24% | coref 修复，但 `chat-03`「你是谁」被判 AMBIGUOUS |
| 第 3 轮（补寒暄/自我介绍规则） | 20/21，95.24% | `admin-01`「停用张三的账号」ambiguous 标志抖动为 true |
| 第 4、5 轮（补「具体动词+对象必须 ambiguous=false」） | 21/21，100% ×2 | 连续两轮稳定 |

结论：同一模型在 21 条用例上存在**单条抖动**，单轮结果不能当作模型能力结论；门槛判定应看连续多轮或扩大用例集。三轮调优全部只改 Nacos 提示词、重启服务，未改一行 Java——这正是 B10 想要的「换模型/改口径是数据决策」。

## 7. 验收证据（ADV-216）

| 项 | 结果 |
| --- | --- |
| `mvn -o -pl api/ai-agent-service -am test -q` | 178 例，0 失败 0 错误（含 `AgentQueryRewriteServiceTest`、`AiAgentPropertiesBindingTest`、`IntentEvalServiceTest`） |
| 中文字面量台账 | 候选 293 条，本次减少 11 条（寒暄词白名单移除） |
| GitNexus impact `AgentQueryRewriteService` | `LOW`（索引落后 HEAD 6 个提交，结论仅作参考） |

## 7.1 验收证据（ADV-217 / B10-4）

| 项 | 结果 |
| --- | --- |
| 评测入口 | `POST /internal/agent/intent-eval/run`（`IntentEvalService`），与线上同一 `AgentQueryRewriteService` |
| 用例与期望 | 全部在 `quality/agent-intent-eval/cases.json`；脚本不含业务问句 |
| 基线 | `intent-fast` 连跑两轮 21/21（100%），明细见 §6 |
| 别名语义 | 请求未传 `modelAliases` 时回落到 `ai-agent.intent.rewrite-model-aliases`，避免评测绕过模型链 |
| 单测 | `IntentEvalServiceTest` 覆盖：空用例拒绝、超上限拒绝、意图/ambiguous/重写片段三类不匹配、异常用例不中断整批、别名回落 |
| 中文字面量台账 | 新增文件不含中文业务话术；内部错误提示与未声明标记用英文（`(missing)` 等），不扩大台账 |
| 多轮口径 | 单轮结果会抖动，评测结论以连续多轮或扩大用例集为准（§6） |

## 8. 明确不做

- 不更换具体模型：换模型属独立技术选型，本批只提供「换得起」的配置位与评测手段（B10-4）。
- 不引入新的推理框架或本地模型。
- 不改变 `AiGatewayClient` 的调用协议与超时语义。
