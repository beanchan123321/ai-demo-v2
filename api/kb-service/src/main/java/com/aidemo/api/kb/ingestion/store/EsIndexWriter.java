package com.aidemo.api.kb.ingestion.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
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

    private final IngestionProperties properties;
    private volatile ElasticsearchClient esClient;

    @Override
    public void deleteByDoc(long tenantId, long docId) {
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
                    .refresh(true)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId))))));
        } catch (IOException ex) {
            throw new IllegalStateException("清理 ES 旧分块失败: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void indexChunks(List<EsChunkDoc> docs) {
        if (!properties.getEs().isEnabled() || docs == null || docs.isEmpty()) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            ensureChunkIndex(client, chunkIndex);
            BulkRequest.Builder bulk = new BulkRequest.Builder()
                    .refresh(co.elastic.clients.elasticsearch._types.Refresh.True);
            for (EsChunkDoc doc : docs) {
                Map<String, Object> body = toEsBody(doc);
                bulk.operations(op -> op.index(idx -> idx
                        .index(chunkIndex)
                        .id(String.valueOf(doc.chunkId()))
                        .document(body)));
            }
            client.bulk(bulk.build());
        } catch (IOException ex) {
            throw new IllegalStateException("写入 ES kb_chunk_idx 失败: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void updateDocStatus(long tenantId, long docId, String docStatus) {
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(docStatus)) {
            return;
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return;
            }
            client.updateByQuery(u -> u
                    .index(chunkIndex)
                    .refresh(true)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_DOC_ID).value(docId)))))
                    .script(Script.of(s -> s
                            .source(ss -> ss.scriptString("ctx._source.doc_status = params.status"))
                            .params("status", JsonData.of(docStatus)))));
        } catch (IOException ex) {
            log.warn("ES 更新 doc_status 失败，降级删除旧版分块以防串台: tenantId={}, docId={}, err={}",
                    tenantId, docId, ex.getMessage());
            deleteByDoc(tenantId, docId);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<Long> listIndexedDocIds(long tenantId, int limit) {
        if (!properties.getEs().isEnabled()) {
            return Set.of();
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, chunkIndex)) {
                return Set.of();
            }
            SearchResponse<Map> resp = client.search(s -> s
                    .index(chunkIndex)
                    .size(Math.max(1, Math.min(limit, 5000)))
                    .source(src -> src.filter(f -> f.includes(FIELD_DOC_ID)))
                    .query(q -> q.term(t -> t.field(FIELD_TENANT_ID).value(tenantId))), Map.class);
            Set<Long> docIds = new LinkedHashSet<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<String, Object> src = hit.source();
                if (src != null && src.get(FIELD_DOC_ID) != null) {
                    Object val = src.get(FIELD_DOC_ID);
                    if (val instanceof Number n) {
                        docIds.add(n.longValue());
                    } else {
                        docIds.add(Long.parseLong(String.valueOf(val)));
                    }
                }
            }
            return docIds;
        } catch (IOException ex) {
            log.warn("ES 列举 doc_id 失败: tenantId={}, err={}", tenantId, ex.getMessage());
            return Set.of();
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

    private synchronized void ensureChunkIndex(ElasticsearchClient client, String index) throws IOException {
        if (indexExists(client, index)) {
            return;
        }
        client.indices().create(c -> c.index(index).mappings(m -> m
                .properties("chunk_id", p -> p.long_(l -> l))
                .properties(FIELD_DOC_ID, p -> p.long_(l -> l))
                .properties("kb_id", p -> p.long_(l -> l))
                .properties("category_id", p -> p.long_(l -> l))
                .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                .properties("acl_roles", p -> p.keyword(k -> k))
                .properties(FIELD_TITLE, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties("content", p -> p.text(t -> t))
                .properties("window_content", p -> p.text(t -> t))
                .properties(FIELD_TAGS, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties(FIELD_BIZ_ENTITY, p -> p.keyword(k -> k))
                .properties(FIELD_DOC_VERSION, p -> p.integer(i -> i))
                .properties(FIELD_EFFECTIVE_DATE, p -> p.keyword(k -> k))
                .properties(FIELD_DOC_STATUS, p -> p.keyword(k -> k))
                .properties(FIELD_ORG_SCOPE, p -> p.keyword(k -> k))
                .properties(FIELD_VISIBLE_ROLES, p -> p.keyword(k -> k))
                .properties(FIELD_AUTHORITY_SCORE, p -> p.double_(d -> d))
                .properties(FIELD_EMBEDDING_MODEL_VERSION, p -> p.keyword(k -> k))));
    }

    private synchronized void ensureAliasIndex(ElasticsearchClient client, String index) throws IOException {
        if (indexExists(client, index)) {
            return;
        }
        client.indices().create(c -> c.index(index).mappings(m -> m
                .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                .properties(FIELD_CLASS_CODE, p -> p.keyword(k -> k))
                .properties(FIELD_CANONICAL_NAME, p -> p.keyword(k -> k))
                .properties(FIELD_ALIASES, p -> p.keyword(k -> k))));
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
