---
topic: kb-service Phase 0 微服务落地与网关/Flyway 口径
conclusion: kb-service 走独立模块 api/kb-service（8092），与现有库共用时 Flyway 需配独立历史表与 baseline-version=0，网关剥离入站 X-Tenant-Id
source: ADV-128 / ADV-129 / ADV-130 / ADV-131 / ADV-132
last_verified: 2026-11-27
class: architecture-pattern
---

## 现状
`api/kb-service` 已作为独立微服务接入 `api/pom.xml`、`admin-gateway`（`/api/kb/**`）、Nacos 与 Docker Compose，Phase 0 实现 `base` 与 `ontology` 两个领域，其余 `ingestion`/`retrieval`/`chat` 为占位包。

## 根因 / 关键约束
1. **Flyway 共库坑**：`kb-service` 默认连 `sys_user` 库（与 `admin-api`/`monitor-service` 同库），若不设置独立 `spring.flyway.table: flyway_schema_history_kb` 与 `baseline-version: 0`，非空库会以默认基线 `1` 初始化从而跳过 `V1__kb_phase0_init.sql`。
2. **逻辑删除唯一键**：`deleted` 列采用 `BIGINT`（`0` 为正常，软删时置为行 `id`），避免 `deleted=1` 时同一租户下无法重建同名/同编码记录。
3. **网关租户防伪造**：`AuthFilter.stripForgedIdentityHeaders` 需同步剥离 `X-Tenant-Id` 与 `X-Acl-Roles`；网关未签发租户头时 `kb-service` 缺省回落 `kb.tenant.default-id:1`。

## 结论
- 56 个服务单测与 34 个网关单测均通过，但真实 MySQL 下的 Flyway 迁移与 Nacos/网关联调仍需在启动容器/数据库后首跑验证。
- 未来 Phase 1 为 `KbApprovedEvent` 加监听器时，必须使用 `@TransactionalEventListener(phase = AFTER_COMMIT)`。

## 复用条件
后续新增 `api/*` 微服务且复用 `sys_user` 库及网关鉴权时，直接复用上述 Flyway 独立历史表配置、`deleted = id` 唯一键范式与网关头剥离机制。
