package com.aidemo.api.kb.ingestion.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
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
 * Elasticsearch 索引写入实现：kb_chunk_idx（BM25）与 kg_entity_alias_idx（实体消歧）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EsIndexWriter implements EsStoreWriter {

    // Sonar S1192：重复字段名提取常量
    private static final String FIELD_TENANT_ID = "tenant_id";
    private static final String FIELD_DOC_ID = "doc_id";
    private static final String FIELD_CLASS_CODE = "class_code";
    private static final String FIELD_CANONICAL_NAME = "canonical_name";
    private static final String FIELD_ALIASES = "aliases";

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
            BulkRequest.Builder bulk = new BulkRequest.Builder().refresh(co.elastic.clients.elasticsearch._types.Refresh.True);
            for (EsChunkDoc doc : docs) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("chunk_id", doc.chunkId());
                body.put(FIELD_DOC_ID, doc.docId());
                body.put("kb_id", doc.kbId());
                body.put("category_id", doc.categoryId());
                body.put(FIELD_TENANT_ID, doc.tenantId());
                body.put("acl_roles", doc.aclRoles() != null ? doc.aclRoles() : "");
                body.put("content", doc.content());
                body.put("window_content", doc.windowContent());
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
                .properties("content", p -> p.text(t -> t))
                .properties("window_content", p -> p.text(t -> t))));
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
