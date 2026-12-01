# ADV-156 知识全景洞察与 LLM Wiki 管理接口与架构契约

- **责任角色**：`solution_architect`
- **关联 PRD**：[ADV-156-kb-insights-and-wiki-prd.md](../../prd/ADV-156-kb-insights-and-wiki-prd.md)
- **目标服务**：`api/kb-service`（端口 `8092`，网关前缀 `/api/kb/**`）

---

## 1. 架构与安全设计约束

1. **网关 HTTP 方法兼容**：
   - `admin-gateway` 路由白名单仅放行 `GET` / `POST`（参见 `web/packages/shared/src/api/kb/index.js`）。
   - 因此更新接口同时提供 `@PutMapping("/pages/{id}")`（满足标准 REST 语义）与 `@PostMapping("/pages/{id}/update")`（网关兼容路由），前端统一调用 `POST /api/kb/wiki/pages/{id}/update`。
2. **租户与空间权限过滤**：
   - 统一通过 `KbBaseService` / `OrgScopeService` 获取当前租户下用户可见的 `List<Long> visibleKbIds`。
   - 若请求指定 `kbId`：校验 `kbBaseMapper.selectById(tenantId, kbId)` 存在且 `orgScopeService.isBaseVisible(base, scope)` 为 `true`，否则抛出 `BusinessException(403/404)`。
   - 若未指定 `kbId` 且 `visibleKbIds.isEmpty()`：直接返回空聚合/空分页，不执行全表扫描。
3. **MyBatis 参数化**：
   - 全部新增 SQL 使用 `<script>` + `#{}` 绑定（`<foreach collection="kbIds" item="kbId" ...>#{kbId}</foreach>`），严禁 `${}` 拼接。
4. **ES 离线降级**：
   - `KbInsightsService` 通过 `ObjectProvider<ElasticsearchClient>` 与 `KbProperties.getEs().isEnabled()` 判断 ES 可用性。
   - ES 不可用或查询异常时记录 `warn` 日志并无缝切换 `DB_FALLBACK`（基于可见文档标题与切片文本做轻量分词统计），保证 HTTP 200 返回。

---

## 2. 知识全景洞察接口契约（`KbInsightsController`）

基础路径：`/api/kb/insights`，公共查询参数：`kbId`（可选 `Long`）、`days`（可选 `Integer`，支持 `7` / `30` / `90` / `null` 表示全部，超出范围裁剪至 `[1, 3650]`）。

| 方法与路径 | 说明 | 核心返回字段（`Result<T>`） |
|---|---|---|
| `GET /overview` | 知识全景 KPI 总览 | `totalDocuments`, `publishedWikis`, `totalWikis`, `coveredCategories`, `totalCategories`, `totalChunks`, `recentDocs7d`, `recentDocs30d`, `dailyTrends[{date, docCount, wikiCount}]` |
| `GET /category-distribution` | 空间→多级分类树分布 | `items[{kbId, kbName, categories[{id, parentId, name, docCount, percentage, empty, stale, lastUpdatedAt, children}]}]` |
| `GET /keyword-distribution` | 高频关键词分布（`topN` 默认 30，上限 60） | `sourceMode`（`ES` / `DB_FALLBACK`）, `keywords[{keyword, weight, docCount, wikiCount, sampleDocIds}]` |
| `GET /content-distribution` | 内容格式/状态/密度/趋势分布 | `fileTypes[{type, count}]`, `approvalStatuses[{status, count}]`, `syncStatuses[{status, count}]`, `chunkDensity[{bucket, count}]`, `weeklyTrends[{period, docCount}]` |
| `GET /topic-graph` | 轻量主题关联图（`maxNodes` 上限 **80**） | `truncated`, `nodes[{id, label, category(CATEGORY/KEYWORD/DOC/WIKI), value, kbId, refId}]`, `links[{source, target, relation, weight}]` |

---

## 3. LLM Wiki 管理接口契约（`KbWikiController`）

基础路径：`/api/kb/wiki`，复用 `KbWikiPage`、`WikiApprovalTarget`（`BizType.WIKI`）、`WikiSynthesizerService` 与 `EsWikiIndexWriter`。

| 方法与路径 | 说明 | 请求 / 响应契约 |
|---|---|---|
| `GET /pages` | 分页列表 | Query: `kbId`, `approvalStatus`（`PENDING`/`APPROVED`/`REJECTED`/`DRAFT`）, `keyword`, `page`(>=1), `size`(1..100)。返回 `PageResult<KbWikiPageVO>` |
| `GET /pages/{id}` | 词条详情 | 校验可见空间；返回 `KbWikiDetailVO`（含 Markdown `summary`、`aliases`、`version`、`sourceDocs[{id, kbId, title, fileType, approvalStatus, syncStatus}]`） |
| `PUT /pages/{id}` & `POST /pages/{id}/update` | 人工修订词条 | Body: `{title, aliases, summary, lastChangeLog, version}`；乐观锁更新，更新后若已发布则尝试刷新 ES 索引（失败仅告警）；返回更新后 `KbWikiDetailVO` |
| `POST /pages/{id}/resynthesize` | 触发异步重新合成 | 校验 `sourceDocIds` 非空与空间权限；标记 `needReview=true`，通过 `@Async` 调用 `WikiSynthesizerService.synthesizeForDocument(...)`；返回 `{accepted: true, message}` |
| `POST /pages/{id}/submit-approval` | 提交审批 | Body: `{comment}`（可选）；委托 `ApprovalService.submit(ApprovalRecord.BizType.WIKI, id, comment)` |

---

## 4. 菜单与权限种子变更

- `ops/mysql/init/09-kb-menu-seed.sql` 增量追加：
  - 菜单：`2026112700000000206`（`知识全景洞察`，`/kb/insights`，`KbInsights`，sort `6`）、`2026112700000000207`（`LLM Wiki 管理`，`/kb/wiki`，`KbWikiManage`，sort `7`）。
  - 权限：`312`（`kb:insights:view`，`/api/kb/insights/**`）、`313`（`kb:wiki:view`，`/api/kb/wiki/**`）、`314`（`kb:wiki:edit`，`/api/kb/wiki/**`），并绑定至默认管理员/知识库角色。
