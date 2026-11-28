# AI 工具链网关迁移（ocr + kodus → 本机 zcode 网关）

> 主题：ocr 与 kodus 的 LLM 网关统一切换到本机 zcode 网关 | 结论：两处已切换并实测连通 | 来源：Bean 会话（2026-11-28） | 最后验证：2026-11-28

## 现状

- 目标网关：`http://127.0.0.1:18080/v1`（宿主机），模型 `glm-5.3-flash`，Key 为本机私有 zcode 网关 Key（`sk-zcode-lan-*`）。
- ocr（`@alibaba-group/open-code-review`，npm 全局装）配置文件：`~/.opencodereview/config.json`，新增 `custom_providers.zcode` 并把活跃 `provider` 指向它；改动即生效无需重启。旧 `ctaigw` 配置备份在 `config.json.bak-20261128`。
- kodus 全栈（compose 项目 `ai-quality-platform`）配置文件：`C:\Users\Administrator\IdeaProjects4\ai-demo\.deploy26\local26-full\quality-platform\.env`，共 6 行：`API_LLM_BASE_URL` / `API_LLM_API_KEY` / `API_LLM_PROVIDER_MODEL` 三行为应用实际读取项；顶部 `AI_GATEWAY_BASE_URL` / `AI_GATEWAY_API_KEY` / `AI_GATEWAY_MODEL_PRIMARY` 同步改保持一致。旧值备份在 `.env.bak-20261128`。

## 根因

- kodus api/worker/webhooks 全部跑在 Docker 容器内，容器里的 `127.0.0.1` 指向容器自身，配置宿主机网关必须写 `http://host.docker.internal:18080/v1`，否则运行时连不上。容器→宿主链路用 `zcode-proxy` 容器内 `wget --post-file` 发真实 chat/completions 请求实测 200。
- 旧网关 `https://ai.ctaigw.cn/v1`（Key `0837...`、主模型 `deepseek-v4.1-flash-1017`）整体下线，由本机 zcode 网关替代。

## 结论

- ocr：`ocr llm test` 输出 `Source: provider:zcode`，连接测试与 tool-call 往返全部 ✓。
- kodus：`docker compose --profile quality up -d` 重建 api/worker/webhooks/web 后，容器内 `printenv` 确认 `API_LLM_BASE_URL=http://host.docker.internal:18080/v1`、模型 `glm-5.3-flash`。
- kodus 配置生效方式：改 `.env` 后必须重建容器（compose up 会自动 recreate 带环境变更的服务），仅 restart 不够。

## 复用条件

- 任何容器内服务访问宿主机本地服务，一律用 `host.docker.internal`，不要照抄宿主视角的 `127.0.0.1`。
- ocr 的 provider 配置改 `~/.opencodereview/config.json` 即可（无需重启进程）；kodus 的 LLM 配置以 `.env` 为准并重建容器。
- 验证链路的可靠姿势：宿主机 curl 直连 + 容器内 wget --post-file 各测一次，两跳都通才算链路闭环。
