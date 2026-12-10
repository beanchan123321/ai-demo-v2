package com.aidemo.api.kb.ingestion.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.Script;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.json.JsonData;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Elasticsearch 索引写入实现：kb_chunk_idx（BM25 + 元数据过滤）与 kg_entity_alias_idx（实体消歧）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EsIndexWriter implements EsStoreWriter {

    private static final String FIELD_TENANT_ID = "tenant_id";
    private static final String FIELD_DOC_ID = "doc_id";
    private static final String FIELD_CLASS_CODE = "class_code";
    private static final String FIELD_CANONICAL_NAME = "canonical_name";
    private static final String FIELD_ALIASES = "aliases";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_TAGS = "tags";
    private static final String FIELD_BIZ_ENTITY = "biz_entity";
    private static final String FIELD_DOC_VERSION = "doc_version";
    private static final String FIELD_EFFECTIVE_DATE = "effective_date";
    private static final String FIELD_DOC_STATUS = "doc_status";
    private static final String FIELD_ORG_SCOPE = "org_scope";
    private static final String FIELD_VISIBLE_ROLES = "visible_roles";
    private static final String FIELD_AUTHORITY_SCORE = "authority_score";
    private static final String FIELD_EMBEDDING_MODEL_VERSION = "embedding_model_version";
    private static final String FIELD_SECTION_PATH = "section_path";
    private static final String FIELD_TOPIC_KEY = "topic_key";
    private static final String FIELD_SCOPE_KEY = "scope_key";
    private static final String FIELD_ACL_MODE = "acl_mode";
    private static final String FIELD_ACL_USERS = "acl_users";
    private static final String FIELD_PERM_BUCKET_HASH = "perm_bucket_hash";

    private final IngestionProperties properties;
    private volatile ElasticsearchClient esClient;
    private final ReentrantLock indexInitLock = new ReentrantLock();
    private final Set<String> initializedIndexes = ConcurrentHashMap.newKeySet();

    private static final int ES_MAX_BATCH_ITEMS = 150;
    private static final long ES_MAX_BATCH_BYTES = 6L * 1024 * 1024;
    private static final int ESTIMATED_DOC_OVERHEAD_BYTES = 512;

    @Override
    public void deleteByDoc(long tenantId, long docId) {
        deleteByDoc(tenantId, docId, RefreshPolicy.FALSE);
    }

    @Override
    public void deleteByDoc(long tenantId, long docId, RefreshPolicy refreshPolicy) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return;
            }
            boolean refreshFlag = toBooleanRefresh(refreshPolicy);
            client.deleteByQuery(d -> d
                    .index(chunkIndex)
                    .refresh(refreshFlag)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId))))));
        } catch (IOException ex) {
            throw new IllegalStateException("清理 ES 旧分块失败: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void deleteByDocExceptVersion(long tenantId, long docId, int keepDocVersion) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return;
            }
            client.deleteByQuery(d -> d
                    .index(chunkIndex)
                    .refresh(false)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId)))
                            .mustNot(m -> m.term(t -> t.field(FIELD_DOC_VERSION).value(keepDocVersion))))));
        } catch (IOException ex) {
            throw new IllegalStateException("清理 ES 旧版本分块失败: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void indexChunks(List<EsChunkDoc> docs) {
        indexChunks(docs, RefreshPolicy.WAIT_FOR);
    }

    @Override
    public void indexChunks(List<EsChunkDoc> docs, RefreshPolicy refreshPolicy) {
        indexChunksToIndex(properties.getEs().getChunkIndex(), docs, refreshPolicy);
    }

    @Override
    public void ensureChunkIndex(String indexName) {
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(indexName)) {
            return;
        }
        try {
            ensureChunkIndex(getClient(), indexName.trim());
        } catch (IOException ex) {
            throw new IllegalStateException("初始化 ES 物理索引失败: index=" + indexName + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void indexChunksToIndex(String indexName, List<EsChunkDoc> docs, RefreshPolicy refreshPolicy) {
        if (!properties.getEs().isEnabled() || docs == null || docs.isEmpty()) {
            return;
        }
        String targetIndex = StringUtils.hasText(indexName) ? indexName.trim() : properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            ensureChunkIndex(client, targetIndex);
            Refresh refresh = toEsRefresh(refreshPolicy);
            List<List<EsChunkDoc>> batches = partitionBatches(docs, ES_MAX_BATCH_ITEMS, ES_MAX_BATCH_BYTES);
            for (List<EsChunkDoc> batch : batches) {
                BulkRequest.Builder bulk = new BulkRequest.Builder().refresh(refresh);
                for (EsChunkDoc doc : batch) {
                    Map<String, Object> body = toEsBody(doc);
                    bulk.operations(op -> op.index(idx -> idx
                            .index(targetIndex)
                            .id(String.valueOf(doc.chunkId()))
                            .document(body)));
                }
                client.bulk(bulk.build());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("写入 ES 索引失败: index=" + targetIndex + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void refreshIndex(String indexName) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String targetIndex = StringUtils.hasText(indexName) ? indexName.trim() : properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (indexExists(client, targetIndex)) {
                client.indices().refresh(r -> r.index(targetIndex));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("刷新 ES 索引失败: index=" + targetIndex + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void switchAlias(String aliasName, String newPhysicalIndex) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        if (!StringUtils.hasText(aliasName) || !StringUtils.hasText(newPhysicalIndex)) {
            throw new IllegalArgumentException("aliasName 与 newPhysicalIndex 不能为空");
        }
        String alias = aliasName.trim();
        String target = newPhysicalIndex.trim();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, target)) {
                throw new IllegalStateException("目标物理索引不存在，禁止切流: " + target);
            }
            Set<String> oldIndices = resolveAliasTargets(client, alias);
            client.indices().updateAliases(u -> {
                for (String oldIdx : oldIndices) {
                    if (!oldIdx.equals(target)) {
                        u.actions(a -> a.remove(r -> r.index(oldIdx).alias(alias)));
                    }
                }
                u.actions(a -> a.add(ad -> ad.index(target).alias(alias)));
                return u;
            });
            log.info("ES 别名原子切流完成: alias={}, newPhysicalIndex={}, removedOld={}", alias, target, oldIndices);
        } catch (IOException ex) {
            throw new IllegalStateException("ES 别名切流失败: alias=" + alias + ", err=" + ex.getMessage(), ex);
        }
    }

    private Set<String> resolveAliasTargets(ElasticsearchClient client, String alias) throws IOException {
        try {
            var resp = client.indices().getAlias(g -> g.name(alias));
            return resp.aliases() != null ? resp.aliases().keySet() : Set.of();
        } catch (co.elastic.clients.elasticsearch._types.ElasticsearchException ex) {
            if (ex.status() == 404) {
                return Set.of();
            }
            throw ex;
        }
    }

    public static List<List<EsChunkDoc>> partitionBatches(List<EsChunkDoc> docs, int maxItems, long maxBytes) {
        List<List<EsChunkDoc>> batches = new ArrayList<>();
        if (docs == null || docs.isEmpty()) {
            return batches;
        }
        List<EsChunkDoc> current = new ArrayList<>();
        long currentBytes = 0L;
        for (EsChunkDoc doc : docs) {
            long est = estimateDocBytes(doc);
            if (!current.isEmpty() && (current.size() >= maxItems || currentBytes + est >= maxBytes)) {
                batches.add(current);
                current = new ArrayList<>();
                currentBytes = 0L;
            }
            current.add(doc);
            currentBytes += est;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    private static long estimateDocBytes(EsChunkDoc doc) {
        long size = ESTIMATED_DOC_OVERHEAD_BYTES;
        if (doc.title() != null) {
            size += doc.title().length() * 3L;
        }
        if (doc.content() != null) {
            size += doc.content().length() * 3L;
        }
        if (doc.windowContent() != null) {
            size += doc.windowContent().length() * 3L;
        }
        return size;
    }

    private static Refresh toEsRefresh(RefreshPolicy policy) {
        if (policy == null) {
            return Refresh.WaitFor;
        }
        return switch (policy) {
            case TRUE -> Refresh.True;
            case WAIT_FOR -> Refresh.WaitFor;
            case FALSE -> Refresh.False;
        };
    }

    private static boolean toBooleanRefresh(RefreshPolicy policy) {
        return policy == RefreshPolicy.TRUE;
    }

    @Override
    public void updateDocStatus(long tenantId, long docId, String docStatus) {
        updateDocStatus(tenantId, docId, docStatus, RefreshPolicy.FALSE);
    }

    @Override
    public void updateDocStatus(long tenantId, long docId, String docStatus, RefreshPolicy refreshPolicy) {
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(docStatus)) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return;
            }
            boolean refreshFlag = toBooleanRefresh(refreshPolicy);
            client.updateByQuery(u -> u
                    .index(chunkIndex)
                    .refresh(refreshFlag)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId)))))
                    .script(Script.of(s -> s
                            .source(ss -> ss.scriptString("ctx._source.doc_status = params.status"))
                            .params("status", JsonData.of(docStatus)))));
        } catch (IOException ex) {
            log.warn("ES 更新 doc_status 失败，降级删除旧版分块以防串台: tenantId={}, docId={}, err={}",
                    tenantId, docId, ex.getMessage());
            deleteByDoc(tenantId, docId, refreshPolicy);
        }
    }

    @Override
    public void updateDocAcl(long tenantId, long docId, String aclMode, String aclRoles,
                             String visibleRoles, String orgScope, String aclUsers, String permBucketHash) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return;
            }
            Map<String, JsonData> params = new LinkedHashMap<>();
            params.put("aclMode", JsonData.of(StringUtils.hasText(aclMode) ? aclMode : "SPACE_INHERIT"));
            params.put("aclRoles", JsonData.of(aclRoles != null ? aclRoles : ""));
            params.put("visibleRoles", JsonData.of(splitCsv(visibleRoles)));
            params.put("orgScope", JsonData.of(splitCsv(orgScope)));
            params.put("aclUsers", JsonData.of(splitCsv(aclUsers)));
            params.put("permBucketHash", JsonData.of(permBucketHash != null ? permBucketHash : ""));
            String scriptSrc = "ctx._source.acl_mode = params.aclMode; "
                    + "ctx._source.acl_roles = params.aclRoles; "
                    + "ctx._source.visible_roles = params.visibleRoles; "
                    + "ctx._source.org_scope = params.orgScope; "
                    + "ctx._source.acl_users = params.aclUsers; "
                    + "ctx._source.perm_bucket_hash = params.permBucketHash;";
            client.updateByQuery(u -> u
                    .index(chunkIndex)
                    .refresh(true)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId)))))
                    .script(Script.of(s -> s
                            .source(ss -> ss.scriptString(scriptSrc))
                            .params(params))));
        } catch (IOException ex) {
            throw new IllegalStateException("ES 原地更新文档 ACL 失败: tenantId=" + tenantId + ", docId=" + docId, ex);
        }
    }

    @Override
    public Set<Long> listIndexedDocIds(long tenantId, int limit) {
        return listIndexedDocIdsPage(tenantId, 0L, Math.max(1, Math.min(limit, 5000))).docIds();
    }

    @Override
    @SuppressWarnings("unchecked")
    public VectorStoreWriter.DocIdPage listIndexedDocIdsPage(long tenantId, long afterChunkId, int pageSize) {
        if (!properties.getEs().isEnabled()) {
            return new VectorStoreWriter.DocIdPage(Set.of(), afterChunkId, false);
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        int safeSize = Math.max(1, Math.min(pageSize, 5000));
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return new VectorStoreWriter.DocIdPage(Set.of(), afterChunkId, false);
            }
            SearchResponse<Map> resp = client.search(s -> s
                    .index(chunkIndex)
                    .size(safeSize)
                    .source(src -> src.filter(f -> f.includes("chunk_id", FIELD_DOC_ID)))
                    .sort(so -> so.field(f -> f.field("chunk_id").order(co.elastic.clients.elasticsearch._types.SortOrder.Asc)))
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.range(r -> r.number(n -> n.field("chunk_id").gt((double) afterChunkId)))))),
                    Map.class);
            Set<Long> docIds = new LinkedHashSet<>();
            long maxChunkId = afterChunkId;
            List<Hit<Map>> hits = resp.hits().hits();
            for (Hit<Map> hit : hits) {
                Map<String, Object> src = hit.source();
                if (src == null) {
                    continue;
                }
                Object chunkVal = src.get("chunk_id");
                if (chunkVal instanceof Number n && n.longValue() > maxChunkId) {
                    maxChunkId = n.longValue();
                } else if (chunkVal != null) {
                    long parsed = Long.parseLong(String.valueOf(chunkVal));
                    if (parsed > maxChunkId) {
                        maxChunkId = parsed;
                    }
                }
                Object val = src.get(FIELD_DOC_ID);
                if (val instanceof Number n) {
                    docIds.add(n.longValue());
                } else if (val != null) {
                    docIds.add(Long.parseLong(String.valueOf(val)));
                }
            }
            boolean hasMore = hits.size() >= safeSize && maxChunkId > afterChunkId;
            return new VectorStoreWriter.DocIdPage(docIds, maxChunkId, hasMore);
        } catch (IOException ex) {
            log.warn("ES 游标列举 doc_id 失败: tenantId={}, afterChunkId={}, err={}", tenantId, afterChunkId, ex.getMessage());
            return new VectorStoreWriter.DocIdPage(Set.of(), afterChunkId, false);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public String resolveCanonicalEntityName(long tenantId, String classCode, String rawName, List<String> aliases) {
        if (!StringUtils.hasText(rawName)) {
            return rawName;
        }
        String trimmed = rawName.trim();
        if (!properties.getEs().isEnabled()) {
            return trimmed;
        }
        String aliasIndex = properties.getEs().getAliasIndex();
        try {
            ElasticsearchClient client = getClient();
            ensureAliasIndex(client, aliasIndex);

            SearchResponse<Map> resp = client.search(s -> s
                    .index(aliasIndex)
                    .size(1)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_CLASS_CODE).value(classCode)))
                            .should(sh -> sh.term(t -> t.field(FIELD_CANONICAL_NAME).value(trimmed)))
                            .should(sh -> sh.term(t -> t.field(FIELD_ALIASES).value(trimmed)))
                            .minimumShouldMatch("1"))), Map.class);

            if (!resp.hits().hits().isEmpty()) {
                Hit<Map> hit = resp.hits().hits().getFirst();
                Object canonical = hit.source() != null ? hit.source().get(FIELD_CANONICAL_NAME) : null;
                if (canonical != null) {
                    return String.valueOf(canonical);
                }
            }

            Set<String> aliasSet = new LinkedHashSet<>();
            aliasSet.add(trimmed);
            if (aliases != null) {
                aliases.stream().filter(StringUtils::hasText).map(String::trim).forEach(aliasSet::add);
            }
            String docId = tenantId + "_" + classCode + "_" + trimmed;
            Map<String, Object> aliasDoc = Map.of(
                    FIELD_TENANT_ID, tenantId,
                    FIELD_CLASS_CODE, classCode,
                    FIELD_CANONICAL_NAME, trimmed,
                    FIELD_ALIASES, new ArrayList<>(aliasSet)
            );
            client.index(i -> i.index(aliasIndex).id(docId).document(aliasDoc));
            return trimmed;
        } catch (IOException ex) {
            log.warn("ES 实体消歧查询失败，回退原名 {}: {}", trimmed, ex.getMessage());
            return trimmed;
        }
    }

    private static Map<String, Object> toEsBody(EsChunkDoc doc) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chunk_id", doc.chunkId());
        body.put(FIELD_DOC_ID, doc.docId());
        body.put("kb_id", doc.kbId());
        body.put("category_id", doc.categoryId());
        body.put(FIELD_TENANT_ID, doc.tenantId());
        body.put("acl_roles", doc.aclRoles() != null ? doc.aclRoles() : "");
        body.put(FIELD_TITLE, doc.title() != null ? doc.title() : "");
        body.put("content", doc.content());
        body.put("window_content", doc.windowContent());
        body.put(FIELD_TAGS, splitCsv(doc.tags()));
        body.put(FIELD_BIZ_ENTITY, doc.bizEntity() != null ? doc.bizEntity() : "");
        body.put(FIELD_DOC_VERSION, doc.docVersion() > 0 ? doc.docVersion() : 1);
        body.put(FIELD_EFFECTIVE_DATE, doc.effectiveDate() != null ? doc.effectiveDate() : "");
        body.put(FIELD_DOC_STATUS, StringUtils.hasText(doc.docStatus()) ? doc.docStatus() : "ACTIVE");
        body.put(FIELD_ORG_SCOPE, splitCsv(doc.orgScope()));
        body.put(FIELD_VISIBLE_ROLES, splitCsv(doc.visibleRoles()));
        body.put(FIELD_AUTHORITY_SCORE, doc.authorityScore() > 0 ? doc.authorityScore() : 1.0);
        body.put(FIELD_EMBEDDING_MODEL_VERSION,
                StringUtils.hasText(doc.embeddingModelVersion()) ? doc.embeddingModelVersion() : "v1");
        body.put(FIELD_SECTION_PATH, doc.sectionPath() != null ? doc.sectionPath() : "");
        body.put(FIELD_TOPIC_KEY, doc.topicKey() != null ? doc.topicKey() : "");
        body.put(FIELD_SCOPE_KEY, doc.scopeKey() != null ? doc.scopeKey() : "");
        body.put(FIELD_ACL_MODE, StringUtils.hasText(doc.aclMode()) ? doc.aclMode() : "SPACE_INHERIT");
        body.put(FIELD_ACL_USERS, splitCsv(doc.aclUsers()));
        body.put(FIELD_PERM_BUCKET_HASH, doc.permBucketHash() != null ? doc.permBucketHash() : "");
        return body;
    }

    private static List<String> splitCsv(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
    }

    private boolean indexExists(ElasticsearchClient client, String index) throws IOException {
        return client.indices().exists(e -> e.index(index)).value();
    }

    private void ensureChunkIndex(ElasticsearchClient client, String index) throws IOException {
        if (initializedIndexes.contains(index)) {
            return;
        }
        indexInitLock.lock();
        try {
            if (initializedIndexes.contains(index) || indexExists(client, index)) {
                initializedIndexes.add(index);
                return;
            }
        client.indices().create(c -> c.index(index)
                .settings(s -> s.analysis(a -> a
                        .filter("code_word_delimiter", f -> f.definition(d -> d.wordDelimiterGraph(w -> w
                                .preserveOriginal(true)
                                .splitOnNumerics(false)
                                .generateWordParts(true)
                                .generateNumberParts(true))))
                        .analyzer("code_identifier_analyzer", an -> an.custom(cu -> cu
                                .tokenizer("whitespace")
                                .filter("code_word_delimiter", "lowercase")))))
                .mappings(m -> m
                .properties("chunk_id", p -> p.long_(l -> l))
                .properties(FIELD_DOC_ID, p -> p.long_(l -> l))
                .properties("kb_id", p -> p.long_(l -> l))
                .properties("category_id", p -> p.long_(l -> l))
                .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                .properties("acl_roles", p -> p.keyword(k -> k))
                .properties(FIELD_TITLE, p -> p.text(t -> t
                        .fields("keyword", f -> f.keyword(k -> k))
                        .fields("code", f -> f.text(ct -> ct.analyzer("code_identifier_analyzer")))))
                .properties("content", p -> p.text(t -> t
                        .fields("keyword", f -> f.keyword(k -> k.ignoreAbove(2048)))
                        .fields("code", f -> f.text(ct -> ct.analyzer("code_identifier_analyzer")))))
                .properties("window_content", p -> p.text(t -> t))
                .properties(FIELD_TAGS, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties(FIELD_BIZ_ENTITY, p -> p.keyword(k -> k))
                .properties(FIELD_DOC_VERSION, p -> p.integer(i -> i))
                .properties(FIELD_EFFECTIVE_DATE, p -> p.keyword(k -> k))
                .properties(FIELD_DOC_STATUS, p -> p.keyword(k -> k))
                .properties(FIELD_ORG_SCOPE, p -> p.keyword(k -> k))
                .properties(FIELD_VISIBLE_ROLES, p -> p.keyword(k -> k))
                .properties(FIELD_AUTHORITY_SCORE, p -> p.double_(d -> d))
                .properties(FIELD_EMBEDDING_MODEL_VERSION, p -> p.keyword(k -> k))
                .properties(FIELD_SECTION_PATH, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties(FIELD_TOPIC_KEY, p -> p.keyword(k -> k))
                .properties(FIELD_SCOPE_KEY, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties(FIELD_ACL_MODE, p -> p.keyword(k -> k))
                .properties(FIELD_ACL_USERS, p -> p.keyword(k -> k))
                .properties(FIELD_PERM_BUCKET_HASH, p -> p.keyword(k -> k))));
            initializedIndexes.add(index);
        } finally {
            indexInitLock.unlock();
        }
    }

    private void ensureAliasIndex(ElasticsearchClient client, String index) throws IOException {
        if (initializedIndexes.contains(index)) {
            return;
        }
        indexInitLock.lock();
        try {
            if (initializedIndexes.contains(index) || indexExists(client, index)) {
                initializedIndexes.add(index);
                return;
            }
            client.indices().create(c -> c.index(index).mappings(m -> m
                    .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                    .properties(FIELD_CLASS_CODE, p -> p.keyword(k -> k))
                    .properties(FIELD_CANONICAL_NAME, p -> p.keyword(k -> k))
                    .properties(FIELD_ALIASES, p -> p.keyword(k -> k))));
            initializedIndexes.add(index);
        } finally {
            indexInitLock.unlock();
        }
    }

    private ElasticsearchClient getClient() {
        if (esClient == null) {
            synchronized (this) {
                if (esClient == null) {
                    List<URI> uris = Arrays.stream(properties.getEs().getUris().split(","))
                            .map(String::trim)
                            .filter(StringUtils::hasText)
                            .map(URI::create)
                            .toList();
                    esClient = ElasticsearchClient.of(b -> {
                        b.hosts(uris);
                        if (StringUtils.hasText(properties.getEs().getPassword())) {
                            b.usernameAndPassword(properties.getEs().getUsername(), properties.getEs().getPassword());
                        }
                        return b;
                    });
                }
            }
        }
        return esClient;
    }

    @PreDestroy
    public void close() throws IOException {
        if (esClient != null) {
            esClient.close();
        }
    }
}
