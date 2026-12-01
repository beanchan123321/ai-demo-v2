# kb-service 技术架构（CURRENT）

状态：与代码实态一致（2026-11-29 核对）。追踪：ADV-147（本文档建档）、ADV-129~130（Phase 0/1 交付）、ADV-141（拆库）、ADV-142（Flyway）。决策依据：ADR-005。

## 1. 服务定位与模块边界

企业智能中枢「知识管理」域独立微服务：知识库空间、文档/切片、本体建模（Class/Property/Relation）、轻量审批状态机与领域事件钩子，Phase 1 起具备 ingestion（清洗/切块/图谱）、retrieval（混合检索/重排）、chat（会话/记忆）能力。包结构 `com.aidemo.api.kb`，分域 `base / chat / common / ingestion / ontology / retrieval`；Controller 不承载持久化，数据边界统一走 Mapper（11 个接口）+ MySQL。上下文贯穿：`TenantInterceptor` 解析网关签名身份头（X-User-Id / X-Tenant-Id / X-Acl-Roles），afterCompletion 必清理；服务间调用经 `InternalAuthFilterConfig` 校验 X-Internal-Token。

## 2. 接口契约

网关路由：`lb://kb-service`，谓词 `Path=/api/kb/**`（gateway/admin-gateway application.yaml）。Controller 共 7 个、端点合计 33（代码核对 2026-11-29）：

| Controller | 基路径 | 端点数 | 说明 |
| --- | --- | --- | --- |
| KbBaseController | /api/kb/bases | 4 | 知识库空间 CRUD |
| KbCategoryController | /api/kb/categories | 2 | 树形分类（防成环移动/删除保护 409） |
| KbDocumentController | /api/kb | 6 | 文档与切片管理 |
| KbChatController | /api/kb/chat | 6 | 会话与问答（ai-gateway 编排） |
| KbGovernanceController | /api/kb/admin | 4 | 治理后台 |
| ApprovalController | /api/kb/approvals/{bizType}/{bizId} | 4 | 审批状态机（CAS + KbApprovedEvent） |
| OntologyController | /api/kb/ontology | 7 | 本体建模（data_type 白名单、version+1） |

状态流转：DRAFT → PENDING(SUBMIT) → APPROVED(APPROVE) / REJECTED(REJECT，comment 必填 400) → PENDING(重提)；仅 APPROVE 发布 `KbApprovedEvent`。分页继承 `BasePageQuery`（单页上限 200）。

## 3. 数据模型

独立库 `kb_service`（ops/mysql/init/10-kb-service.sql），业务表 11 张：`kb_approval_record / kb_base / kb_category / kb_chat_message / kb_chat_session / kb_chunk / kb_document / kb_wiki_page / ont_class / ont_property / ont_relation`，另含模块专属 Flyway 历史表 `flyway_schema_history_kb`（ADV-142）。列定义与逻辑外键以 `docs/architecture/data/DICTIONARY.md` 知识库域为准。迁移：`src/main/resources/db/migration/` V1（phase0 init）→ V8（org_user_acl）共 8 个脚本，baseline-version=1，严禁修改已执行脚本（表归属 SSOT）。

## 4. 配置要点

端口 `${SERVER_PORT:8092}`；运行配置由 Nacos 承载（config import `kb-service.yaml` + `nacos-common.yaml`），本地仅保留引导与兜底：数据源 `${KB_DB_NAME:kb_service}`（凭据走环境变量）；`aidemo.internal-token` 服务间鉴权；`kb.tenant.default-id=1`（网关剥离入站租户头）；`kb.ai-gateway.*` 指向 ai-gateway-service:8093 并声明 8 个 logic code（embed-default / extract-json / wiki-synthesizer / intent-fast / intent-router / rerank-default / chat-fast / chat-strong）；检索参数（wiki-hit-threshold 0.78、rrf-k 60、vector/bm25 top-k 10、final-top-k 5、rerank-min-candidates 5）；ingestion chunk 300/overlap 40/window 300；Milvus 集合 `kb_chunk_vec`（`KB_MILVUS_ENABLED` 可关）。

## 5. 依赖与失败边界

| 依赖 | 用途 | 失败边界 |
| --- | --- | --- |
| MySQL kb_service | 主数据与审批 | 连接失败启动失败；写操作走 Service 层外键校验 |
| Milvus | 向量检索 | `KB_MILVUS_ENABLED=false` 可降级关闭 |
| Elasticsearch | BM25 混合检索 | ES_URIS 注入；不可用时向量/SQL 通道仍可用 |
| ai-gateway-service | 嵌入/抽取/对话统一调用 | base-url 不可达时 ingestion/chat 失败并上抛，不静默吞错 |

## 6. 部署

compose 服务名 `kb-service`（profile data-stack，镜像 ai-v2/kb-service:local，Dockerfile ops/docker/Dockerfile.kb-service），注入 AI_GATEWAY_URL / MILVUS_URI / MILVUS_TOKEN / ES_URIS。健康检查走 actuator；日志脱敏经 `DesensitizedSqlLogImpl`。

## 7. 前端映射

微应用 `web/apps/kb`，路由 4 页：kb/bases（知识库空间）、kb/documents（文档管理）、kb/approvals（审批中心）、kb/ai-models（AI 模型配置，消费 @web/shared/src/api/aiGateway）；本体建模入口已于 2026-12-01 收口至企业本体中枢 `/ontology`，kb 内仅保留本体审批流。权限码 kb:base/doc/ontology/approval/ai-model:view 对齐 ops/mysql/init/09-kb-menu-seed.sql。

## 8. 版本记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
| --- | --- | --- | --- | --- |
| v1.0 | 2026-11-29 | ADV-147 建档：按代码实态反推（7 Controller/33 端点/11 业务表/Flyway V1~V8/前端 5 页）；对应拆分决策 ADR-005 | solution_architect（主控代执行） | Bean 2026-11-29「待建都要建」指令 |
| v1.1 | 2026-12-01 | 前端映射 5 页→4 页：本体建模菜单收口至企业本体中枢 `/ontology`；kb 后端本体接口与本体审批流不变 | solution_architect（主控代执行） | Bean 2026-12-01「先执行第一步」指令 |
