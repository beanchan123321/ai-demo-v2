# kodus + ocr 代码审查工具链接入（ADV-144/149）

> 来源：2026-11-28 Codex 会话（Bean 指令：接入 kodus 与 ocr，审查工具合理分配到 Agent 工作规范）| 最后验证 2026-11-28

## 核心结论

1. **三层分工口径（不互替）**：Kodus 负责 PR/commit 级 AI 审查（平台）；ocr（OpenCodeReview CLI）负责本地 diff 自审；Sonar 保持静态规则门禁。
2. **角色分配**（agents/registry.json + 6 个 TOML + 5 个 runbook 已同步）：
   - code_reviewer / security_engineer / main_orchestrator → +kodus
   - java_developer / vue_developer → +ocr
   - code_reviewer 额外 +ocr（本地 diff 评审与 delegate 分派）
3. **MCP 配置双端独立，junction 软链不覆盖**：Codex=`~/.codex/config.toml`（`codex mcp add kodus --url http://127.0.0.1:13331/mcp`），Antigravity=`~/.gemini/config/mcp_config.json` 手工加 kodus.url。AGENTS.md 的 junction 只共享指令文件，MCP 配置两边各管各的。

## 关键环境事实（2026-11-28 实测）

- Kodus 栈：Docker Compose 自托管（`C:\Users\Administrator\IdeaProjects4\ai-demo\.deploy26\local26-full\quality-platform\docker-compose.yml`，project=ai-quality-platform，profile=quality），服务名 api/worker/webhooks/web。
- 端口：api=13331（MCP+REST）、webhooks=13333、web=13000。
- MCP 端点：`http://127.0.0.1:13331/mcp`，22 个 KODUS_* 工具。
- CLI 触发：`POST http://127.0.0.1:13331/cli/review?teamId=<teamId>`，header `x-team-key` + `x-kodus-async:true`，返回 jobId 轮询 `GET /cli/review/jobs/<jobId>`。
- 登录：chenhaibin@aidemo.local；organizationId=076e4c1a-6401-4bc7-9ee5-0696e2774ae0；teamId=b2924a22-b2b6-493e-b199-2c82f916dab2；repo uuid=029f6af4-50ad-4d0f-8776-95e7937750db。
- LLM：走本机 zcode 网关 `http://127.0.0.1:18080/v1` + glm-5.3-flash（Kodus 栈 .env KODUS_API_TOKEN）。
- ocr：npm 全局 `@alibaba-group/open-code-review@1.14.4`，配置 `~/.opencodereview/config.json`（provider=zcode）。

## 已知坑

- `kodus-mcp-manager` 服务官方 compose 不含，`handleIntegration` DNS 失败不阻断主流程。
- GitHub webhook 回调地址是内网 IP（192.168.100.16:13333），云端 GitHub 推送不进内网 → 自动触发受限，需内网穿透（ngrok/cloudflare tunnel）才通；CLI 触发链路不受影响（实测 jobId COMPLETED 19.4s）。
- GITLAB 集成已彻底清退（Bean 指令），GitHub 为唯一绑定平台。
- registry.json 用 Python json.dump 重写会把 `"jira", "notion"` 拆成多行并丢结尾换行——改这个文件必须用 apply_patch 精准编辑，不要脚本全量重写。

## 遗留待办

- Antigravity 的 mcp_config.json 纯 url 字段是否生效需实际加载验证。
- Codex 会话内 kodus MCP 工具需重启 Codex 后才可见（本会话无法验证）。
