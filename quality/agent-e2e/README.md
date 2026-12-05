# agent-e2e —— Agent 工作台基线回归

把「靠人肉记忆验收」变成一条命令。每批改动前后都跑同一套用例，避免行为漂移。

## 用法

```powershell
$env:AIDEMO_INTERNAL_TOKEN = "<内部令牌>"      # 只放环境变量，不入库
$env:AGENT_USER_ID = "<有权限快照的真实用户>"  # 必填，无默认值
py -3 quality/agent-e2e/run_baseline.py
py -3 quality/agent-e2e/run_baseline.py --only count-1203
```

可选环境变量：`AGENT_BASE_URL`（默认 `http://127.0.0.1:19095`）、`AGENT_TENANT_ID`。

`AGENT_USER_ID` 必须是 Redis `auth:permissions:{userId}` 中有权限快照、且具备 `warehouse:dataset:view` 的真实用户。
不同环境用户 ID 不同，所以不设默认值。取错用户时现象是「数据集清单读取失败」，不是 403——先看 `ai-agent-service` 日志里的权限码。

本地取值示例（Docker 环境）：

```powershell
$env:AIDEMO_INTERNAL_TOKEN = (docker exec ai-v2-ai-agent-service printenv AIDEMO_INTERNAL_TOKEN).Trim()
```

## 约定

- **问句与期望值只在 `cases.json` 维护**，脚本不含业务字面量；新增用例改 JSON 即可。
- 答案取自 SSE 的 `token` 事件累加；`error` 事件直接判该用例失败。
- 报告写入 `.artifacts/agent-e2e/`（已 gitignore），含完整答案，便于 diff。
- 数值型期望是**数据快照**。数据增长导致失配时，先确认是数据变化还是行为回归，再改 `cases.json`，并在提交信息里写明原因。
- 鉴权需要两组头：服务间令牌 `X-Internal-Token`（头名可在 `cases.json` 的 `internalTokenHeader` 改）+ 用户身份签名 `X-User-Id` / `X-User-Ts` / `X-User-Sig`。只发身份签名会被内部鉴权过滤器 403。
- 令牌只从环境变量读取，报告里不回显令牌。

## 当前基线

2026-12-05 全量运行：8/8 PASS（`baseline-20261205-104026.json`）。
