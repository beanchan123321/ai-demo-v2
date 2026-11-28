# ADR-005 kb-service / monitor-service / ai-gateway-service 三域服务拆分

状态：已决策（追溯登记，2026-11-29）。关联：ADV-129~130（kb Phase 0/1）、ADV-141（拆库）、ADV-142（Flyway）、ADV-147（建档）；批准链：服务拆分与独立库为 Bean 已授权的既有决策（ADV-129 建单、ADV-141 指令），本文按 SPEC-SYSTEM-ARCHITECTURE-04 补 ADR 登记。

## 背景

知识库、监控、AI 网关三域已上线运行（api/kb-service:8092、api/monitor-service:8091、api/ai-gateway-service:8093，compose 30 服务含三者，网关路由 /api/kb/**、/api/monitor/**、/api/ai-gateway/**），但仓库 docs/architecture/ 与 Notion 02 分区无服务级文档与 ADR 登记（ADV-147 欠账）。

## 选项对比

| 选项 | 评估 |
| --- | --- |
| 并入 admin-api | 违反 ADV-13 微服务化边界；监控域与知识库域发布/检索节奏与管理端耦合，Schema 变更互相阻塞 |
| 独立微服务（已采用） | 按业务边界独立发布与扩缩容；各域独立库（kb_service / monitor_db / ai_gateway）与独立 Flyway 历史表，符合 ADV-141 拆库与 ADV-142 表归属 SSOT |

## 决策

三域保持独立微服务与独立库：kb-service（8092，kb_service 库，11 业务表）、monitor-service（8091，monitor_db 库，7 业务表）、ai-gateway-service（8093，ai_gateway 库，3 业务表）；统一接入 Nacos + admin-gateway + 内部令牌鉴权；Flyway 模块专属历史表（flyway_schema_history_kb / monitor / ai_gw）。

## 后果

- 正面：Schema 变更按模块迁移闭环（db-schema-sync 四步）；监控独立数据面不拖累管理端；知识库检索依赖（Milvus/ES）故障不影响 AI 网关与监控面。
- 代价：三套独立部署面与配置（Nacos 三个 yaml），运维面从单服务扩展为 30 服务 compose 编排。
- 回滚方式：服务拆分不可就地回滚到单服务；故障回滚按 compose 镜像版本回退（不涉及数据结构回滚，Flyway 历史表只增不改）。

## 验证与证据

模块边界/接口/数据模型核对记录见三份 CURRENT.md（docs/architecture/kb-service/、monitor-service/、ai-gateway-service/，2026-11-29 代码实态核对）；网关路由 gateway/admin-gateway application.yaml；建库脚本 ops/mysql/init/10、05、11；本 ADR 状态随三份文档进 Notion 02 分区（ADV-147）。
