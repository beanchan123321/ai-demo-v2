# agent-intent-eval —— 意图判定评测

把「换模型靠感觉」变成一条命令。同一套问句可对任意模型别名重跑，输出准确率、混淆矩阵与失败明细。

## 用法

```powershell
$env:AIDEMO_INTERNAL_TOKEN = (docker exec ai-v2-ai-agent-service printenv AIDEMO_INTERNAL_TOKEN).Trim()
py -3 quality/agent-intent-eval/run_intent_eval.py
py -3 quality/agent-intent-eval/run_intent_eval.py --model-alias intent-fast --model-alias intent-backup
py -3 quality/agent-intent-eval/run_intent_eval.py --cases other.json --min-accuracy 0.9
```

可选环境变量：`AGENT_BASE_URL`（默认 `http://127.0.0.1:19095`）。

## 约定

- **问句与期望值只在 `cases.json` 维护**，脚本不含业务字面量；新增用例改 JSON 即可。
- 判定走服务端线上同一个 `AgentQueryRewriteService`（`POST /internal/agent/intent-eval/run`），评测与线上同源。
- 期望字段均可选：`expectedIntent`、`expectedAmbiguous`、`expectedRewrittenContains`；未声明即不参与判定。
- `modelAliases` 为空时用服务端 `ai-agent.intent.rewrite-model-aliases` 的降级链；传了就按传入顺序评测。
- 报告写入 `.artifacts/agent-intent-eval/`（已 gitignore），含完整判定明细，便于 diff。
- 令牌只从环境变量读取，报告里不回显令牌。

## 当前基线

见 `docs/architecture/ai-agent-platform/B10-intent-config-20261205.md` 的验收证据章节。
