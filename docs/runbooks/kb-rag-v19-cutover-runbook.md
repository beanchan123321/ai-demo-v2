# 知识库 RAG 全链路治理 V19 生产上线与回滚 Runbook

> 适用范围：`kb-service`、`ai-gateway-service`、`web (@web/agent)`  
> 关联变更：`V19__kb_rag_schema_unification.sql`、Step 1~5 全链路治理改造（Epic `ADV-128` / Story `ADV-276`）

---

## Step 0：发布前检查（Pre-flight）

1. **数据库备份与窗口确认**：
   - 确认 MySQL 8.4 已完成全量快照或逻辑备份（重点：`kb_document`、`kb_chunk`、`kb_wiki_page`、`kb_async_task`、`kb_knowledge_gap`）。
   - 检查 `kb_knowledge_gap` 历史数据量；`V19` 内置幂等去重逻辑（按 `(tenant_id, kb_id, query_hash)` 聚合 `hit_count` 后建唯一索引）。
2. **中间件与 96G GPU 算力基线确认**：
   - 确认 Redis 7.4、RocketMQ 5.3、Milvus 2.4、Elasticsearch 9.4 健康可用。
   - 确认 `ai-gateway-service` 三池信号量配置与本地 GPU 并发上限对齐（在线推理优先、Rerank/Embed 中优、慢通道抽取/合成低优）。
3. **ES 索引别名准备（首次蓝绿切流说明）**：
   - 若存量环境 `kb_chunk_idx` / `kb_wiki_idx` 为实体索引而非别名，需先建带版本号的新物理索引（如 `kb_chunk_idx_v19`、`kb_wiki_idx_v19`）并完成重刷，再在维护窗口移除同名旧实体索引后绑定别名（或直接通过配置切换索引名）。

---

## Step 1：数据库迁移（Flyway `V19`）

1. 先滚动发布兼容 `V19` 列的 `ai-gateway-service` 与 `kb-service` 新镜像（或由 `kb-service` 启动自动执行 Flyway `V19__kb_rag_schema_unification.sql`）。
2. 核验 `flyway_schema_history_kb` 中 `V19` 状态为 `success = 1`：
   ```sql
   SELECT version, description, success, installed_on
   FROM flyway_schema_history_kb
   ORDER BY installed_rank DESC LIMIT 5;
   ```
3. 核验核心新增列与索引就绪：
   - `kb_document`: `topic_key`, `scope_key`, `acl_mode`, `idx_kb_doc_variant`, `idx_kb_doc_comp_scan`
   - `kb_chunk`: `section_path`, `topic_key`, `scope_key`, `idx_kb_chunk_variant`
   - `kb_wiki_page`: `topic_key`, `scope_key`, `idx_kb_wiki_variant`
   - `kb_async_task`: `lease_expire_at`, `locked_by`, `idx_kb_task_lease`
   - `kb_knowledge_gap`: `query_hash`, `last_hit_at`, `uk_kb_gap_tenant_kb_hash`

---

## Step 2：存量元数据回填（Dry-Run 校验 -> 正式回填）

1. **先执行 Dry-Run 演练**（不落库、不失效缓存）：
   ```bash
   curl -X POST "http://<kb-service>/api/kb/admin/backfill/metadata" \
     -H "Content-Type: application/json" \
     -d '{"dryRun": true, "batchSize": 200}'
   ```
   - 核查返回 `scanned`、`updated` 及 `samples` 中的 `topicKey`、`scopeKey`、`aclMode`、`permBucketHash` 是否符合预期。
2. **执行正式回填**（按租户或全量游标分页）：
   ```bash
   curl -X POST "http://<kb-service>/api/kb/admin/backfill/metadata" \
     -H "Content-Type: application/json" \
     -d '{"dryRun": false, "batchSize": 200}'
   ```
   - 回填完成后自动递增 Redis `kb:acl:ver:{tenantId}` 与 `kb:ver:{kbId}`，避免旧缓存污染。

---

## Step 3：ES 蓝绿新索引重建 + 快通道安全重刷

> **铁律**：重刷严禁触发慢通道（Neo4j 图谱抽取 / Wiki LLM 合成），防止打爆 96G GPU 算力。

1. **触发快通道安全重刷**（写入新物理索引 `kb_chunk_idx_v19` 与 `kb_wiki_idx_v19`，`RefreshPolicy.FALSE` 批量写入）：
   ```bash
   curl -X POST "http://<kb-service>/api/kb/admin/reindex/fast-lane" \
     -H "Content-Type: application/json" \
     -d '{
       "dryRun": false,
       "includeWikiEsReindex": true,
       "targetChunkIndex": "kb_chunk_idx_v19",
       "targetWikiIndex": "kb_wiki_idx_v19",
       "batchSize": 200,
       "useAsyncQueue": false
     }'
   ```
   - 若需重算 Embedding（例如更换向量模型），先走 `/api/kb/admin/embedding/blue-green/rebuild` -> `/switch`，或传 `useAsyncQueue: true`（仅投递 `LANE_FAST` 任务，受 50% 多租户公平调度与 `rerank-embed` 信号量保护）。
2. **核验新物理索引文档数**：
   - 确认 `kb_chunk_idx_v19` 与 `kb_wiki_idx_v19` 文档数与 MySQL `APPROVED + ACTIVE` 基线一致，且 `slowLaneSkipped == true`。
3. **原子切流 ES 别名**：
   ```bash
   curl -X POST "http://<kb-service>/api/kb/admin/es/blue-green/switch" \
     -H "Content-Type: application/json" \
     -d '{"aliasName": "kb_chunk_idx", "newPhysicalIndex": "kb_chunk_idx_v19", "wikiIndex": false}'

   curl -X POST "http://<kb-service>/api/kb/admin/es/blue-green/switch" \
     -H "Content-Type: application/json" \
     -d '{"aliasName": "kb_wiki_idx", "newPhysicalIndex": "kb_wiki_idx_v19", "wikiIndex": true}'
   ```

---

## Step 4：前端发布与黄金评测回归验收

1. 发布 `@web/agent` 构建产物（含 `citationVerified` / `invalidCitations` 防幻觉角标提示）。
2. 在测试/预发或影子知识库执行 `KbEvalService` 黄金评测：
   - 触发 `seedStandard25Scenarios` + `seedV19GoldenScenarios` 并跑批 `runEval`，确认 `Hit Rate@5`、否定词/拒答、型号精确召回（`S5700-28P` / `ERR_409`）及多变体澄清/配额全部通过。
3. 核验 Micrometer 指标与日志：
   - `kb.async_task.dead.count == 0`
   - 无 ES `too_many_clauses`（>2000 篇文档租户正常返回）
   - 无 `ai-gateway-service` 熔断误开启

---

## Step 5：回滚方案（Rollback）

1. **ES 别名秒级回切**：
   - 若新物理索引出现异常，立即调用 `/api/kb/admin/es/blue-green/switch` 将 `kb_chunk_idx` / `kb_wiki_idx` 切回旧物理索引。
2. **Embedding 向量集合回切**：
   - 调用 `/api/kb/admin/embedding/blue-green/switch` 切回上一稳定 `targetCollection` 与 `targetModelVersion`（自动同步 Redis 配置）。
3. **应用版本回滚**：
   - 将 `kb-service`、`ai-gateway-service`、`web` 回滚至上一稳定镜像版本；`V19` 为纯增量兼容列（除 `kb_knowledge_gap` 去重外无破坏性变更），无需回滚 MySQL DDL 即可兼容旧版本读写。
4. **缓存清理**：
   - 回滚后清理或递增 Redis `kb:acl:ver:*` / `kb:ver:*` 防止旧格式缓存残留。
