---
jira_key: ADV-129
issue_type: 故事
epic_key: ADV-128
status: In Progress
owner: Bean
---

# kb-service Phase 0 需求规格说明书（PRD）

> **关联 Jira**：`ADV-129`（所属 Epic：`ADV-128`）  
> **关联文档**：`docs/prd/ADV-129-kb-service-phase0-prd.md`

## 1. 背景与目标
- **业务背景**：服务企业智能中枢（Enterprise Intelligence Hub）的知识管理与 AI 决策底座能力，建设统一的知识库空间、树形文档分类、文档与切片存储、本体建模（Class/Property/Relation）及轻量级发布审批闭环。
- **核心目标**：
  1. 交付独立微服务 `api/kb-service`（端口 `8092`），接入 Nacos 服务发现/配置与 `admin-gateway`（`/api/kb/**`）。
  2. 仅依赖 MySQL + Flyway 完成 8 张核心基础表初始化与 CRUD，预留 `ingestion` / `retrieval` / `chat` 扩展包及多租户上下文拦截器。
  3. 提供通用轻量级审批状态机与 `KbApprovedEvent` 领域事件钩子，为 Phase 1 异步向量化/图谱同步留好入口。
- **非目标（Out of Scope）**：本期不引入 Milvus、Elasticsearch、Neo4j、Spring AI 2.1，不实现文档解析、向量检索或对话。

## 2. 用户故事
- **Story 1（知识库与分类）**：As a 知识管理员, I want 创建知识库并维护树形分类（含防误删与防成环移动校验）, so that 企业知识资产按业务域清晰归档。
- **Story 2（文档与切片）**：As a 内容编辑, I want 维护文档及手工切片，并在草稿/驳回态修改后提交审批, so that 只有审核通过的知识才能进入后续检索索引。
- **Story 3（本体建模）**：As a 知识图谱建模师, I want 维护本体概念类（树形与版本）、属性（数据类型白名单）及类间关系，并走发布审批, so that 上层知识抽取有统一的 Schema 约束。

## 3. 核心业务规则与状态流转
- **核心规则**：
  1. **多租户与身份**：请求经过 `TenantInterceptor` 解析 `X-User-Id`（必须带网关签名，缺失/无效返回 401）、`X-Tenant-Id`（缺失取 `kb.tenant.default-id:1`，非法返回 400）、`X-Acl-Roles` 存入 `TenantContext`（`afterCompletion` 必清理）；所有查询与写入强制带 `tenant_id`。
  2. **逻辑删除与唯一键**：所有表 `deleted` 为 `BIGINT`，`0` 表示正常，删除时置为行 `id`，保障唯一键在删后可重建同名/同编码记录；外键由 Service 校验。
  3. **分类树与删除保护**：`kb_category` 通过 `parent_id` + `ancestors` 维护路径，禁止移动到自身或后代下；删除前校验存在子分类或关联文档则拒绝（409）。
  4. **可编辑态约束**：文档、切片以及本体 Class/Property/Relation 仅在其主对象处于 `DRAFT` 或 `REJECTED` 时允许修改/删除；`OntClass` 每次编辑 `version + 1`。
  5. **领域事件钩子**：`ApprovalService.approve` 在 CAS 更新与追加审批记录后发布 `KbApprovedEvent`（仅带标识）；`SUBMIT` / `REJECT` 不发布。
- **状态流转**：

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING: SUBMIT
    PENDING --> APPROVED: APPROVE
    PENDING --> REJECTED: REJECT (comment必填)
    REJECTED --> PENDING: SUBMIT (修改重提)
```

## 4. 异常与边界条件
- **并发 / 幂等**：审批流转使用 SQL 乐观锁 `WHERE id = #{id} AND tenant_id = #{tenantId} AND approval_status = #{from} AND deleted = 0`，影响行数不为 1 抛出 409 并发冲突异常。
- **权限与安全**：网关 `AuthFilter` 入口无条件剥离入站 `X-Tenant-Id` 与 `X-Acl-Roles`；服务间调用通过 `InternalAuthFilterConfig` 校验 `X-Internal-Token` 与身份头签名。
- **空值与极值**：`REJECT` 缺少非空 `comment` 返回 400；分页查询继承 `BasePageQuery`（单页上限 200）；本体 `data_type` 严格校验白名单（`STRING/INT/DECIMAL/BOOLEAN/DATE/DATETIME/ENUM`）。

## 5. 验收标准（Given-When-Then）
- **AC-1（多租户隔离与鉴权）**：
  - **Given** 请求未携带有效网关签名身份头
  - **When** 访问 `/api/kb/**` 任意业务接口
  - **Then** 拦截器返回 401 且 `TenantContext` 不残留。
- **AC-2（分类树与删除保护）**：
  - **Given** 分类下存在子分类或未删除文档
  - **When** 调用 `DELETE /api/kb/categories/{id}`
  - **Then** 返回 409 拒绝删除并保留原数据。
- **AC-3（审批状态机与事件钩子）**：
  - **Given** 文档或本体类处于 `PENDING` 状态
  - **When** 调用 `POST /api/kb/approvals/{bizType}/{bizId}/approve`
  - **Then** 状态 CAS 更新为 `APPROVED`、写入 `kb_approval_record` 并发布一次 `KbApprovedEvent`；若为 `REJECT` 且无 `comment` 则返回 400。
