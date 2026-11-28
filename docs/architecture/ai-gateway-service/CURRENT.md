# ai-gateway-service 技术架构（CURRENT）

状态：与代码实态一致（2026-11-29 核对）。追踪：ADV-147（本文档建档）、ADV-141（拆库 ai_gateway）、ADV-142（Flyway）。决策依据：ADR-005。

## 1. 服务定位与模块边界

企业智能中枢「AI 决策」域的统一 AI 调用网关：模型配置管理、内部统一调用面（嵌入/抽取/对话等 logic code 编排入口）与护栏/租户配额。包结构 `com.aidemo.api.aigateway`（config/controller/dto/entity/mapper/service）；Controller 不承载持久化，数据边界走 Mapper（3 个接口）+ MySQL。对内调用统一经 X-Internal-Token 与网关签名身份头校验。

## 2. 接口契约

两个暴露面，暴露策略不同（网关只放配置管理，internal 面不对外）：

| Controller | 基路径 | 端点数 | 暴露策略 |
| --- | --- | --- | --- |
| ModelConfigController | /api/ai-gateway/models | 3 | 网关路由 `Path=/api/ai-gateway/**`（仅配置管理接口） |
| InternalAiController | /internal/ai/v1 | 4 | 仅服务间调用（kb-service 等经 AI_GATEWAY_URL 直连），网关不暴露 |

合计端点 7（代码核对 2026-11-29）。内部调用契约以 logic code 为准（kb-service 侧声明 embed-default / extract-json / wiki-synthesizer / intent-fast / intent-router / rerank-default / chat-fast / chat-strong 八类）。

## 3. 数据模型

独立库 `ai_gateway`（ops/mysql/init/11-ai-gateway.sql），业务表 3 张：`ai_model_config / ai_tenant_quota / ai_usage_log`（模型配置、租户配额、调用用量审计），另含模块专属 Flyway 历史表 `flyway_schema_history_ai_gw`（ADV-142）。迁移：`src/main/resources/db/migration/` V1（ai_gateway_init）→ V2（ai_gateway_guardrail_quota）；列定义以 `docs/architecture/data/DICTIONARY.md` AI 网关域为准。

## 4. 配置要点

端口 `${SERVER_PORT:8093}`；运行配置由 Nacos 承载（`ai-gateway-service.yaml` + `nacos-common.yaml`）。关键安全配置：`ai-gateway.aes-key` 必须注入（AES-256-GCM，32 字符或 Base64 32 字节，严禁硬编码，未注入启动检查报错）；`ai-gateway.default-tenant-id=1`；`aidemo.internal-token` 服务间鉴权；凭据走环境变量不落仓库。actuator 暴露 health/info/prometheus（健康详情 show-details=never）。

## 5. 依赖与失败边界

| 依赖 | 用途 | 失败边界 |
| --- | --- | --- |
| MySQL ai_gateway | 模型配置/配额/用量 | 连接失败启动失败 |
| 上游 LLM（spring-ai-openai，DashScope 兼容协议） | 推理/嵌入 | 上游失败按调用面返回错误并记录 ai_usage_log，不静默重试放大 |
| Redis | 配额/会话态 | data-redis 引入，不可用时按实现降级（以代码为准，不编造细节） |

## 6. 部署

compose 服务名 `ai-gateway-service`（profile data-stack，镜像 ai-v2/ai-gateway-service:local，Dockerfile ops/docker/Dockerfile.ai-gateway-service）；kb-service 容器内经 `http://ai-gateway-service:8093` 调用。

## 7. 前端映射

AI 模型配置页挂知识库微应用：`web/apps/kb/src/pages/AiModelManage.vue`（路由 kb/ai-models，权限 kb:ai-model:view），API 层经 `web/packages/shared/src/api/aiGateway`。

## 8. 版本记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
| --- | --- | --- | --- | --- |
| v1.0 | 2026-11-29 | ADV-147 建档：按代码实态反推（2 Controller/7 端点/3 业务表/Flyway V1~V2）；对应拆分决策 ADR-005 | solution_architect（主控代执行） | Bean 2026-11-29「待建都要建」指令 |
