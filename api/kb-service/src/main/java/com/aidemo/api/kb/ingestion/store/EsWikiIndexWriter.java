package com.aidemo.api.kb.ingestion.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.aidemo.api.kb.base.entity.KbWikiPage;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Elasticsearch kb_wiki_idx 查重与同步写入实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EsWikiIndexWriter implements WikiEsWriter {

    // Sonar S1192：重复字段名提取常量
    private static final String FIELD_TENANT_ID = "tenant_id";
    private static final String FIELD_KB_ID = "kb_id";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_ALIASES = "aliases";
    private static final String FIELD_ENTITY_IDS = "entity_ids";
    private static final String FIELD_WIKI_ID = "wiki_id";

    private final IngestionProperties properties;
    private volatile ElasticsearchClient esClient;

    @Override
    public Optional<Long> findDuplicateWikiId(long tenantId, long kbId, String docTitle, List<String> entityIds) {
        if (!properties.getEs().isEnabled()) {
            return Optional.empty();
        }
        String wikiIndex = properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, wikiIndex)) {
                return Optional.empty();
            }
            List<String> terms = new ArrayList<>();
            if (StringUtils.hasText(docTitle)) {
                terms.add(docTitle.trim());
            }
            if (entityIds != null) {
                entityIds.stream().filter(StringUtils::hasText).map(String::trim).forEach(terms::add);
            }
            if (terms.isEmpty()) {
                return Optional.empty();
            }
            String queryText = String.join(" ", terms);
            SearchResponse<Map> resp = client.search(s -> s
                    .index(wikiIndex)
                    .size(1)
                    .query(q -> q.bool(b -> b
                            .filter(f -> f.term(t -> t.field(FIELD_TENANT_ID).value(tenantId)))
                            .filter(f -> f.term(t -> t.field(FIELD_KB_ID).value(kbId)))
                            .should(sh -> sh.match(m -> m.field(FIELD_TITLE).query(queryText)))
                            .should(sh -> sh.match(m -> m.field(FIELD_ALIASES).query(queryText)))
                            .should(sh -> sh.terms(t -> t.field(FIELD_ENTITY_IDS).terms(v -> v.value(
                                    terms.stream().map(co.elastic.clients.elasticsearch._types.FieldValue::of).toList()))))
                            .minimumShouldMatch("1"))), Map.class);

            if (!resp.hits().hits().isEmpty()) {
                Hit<Map> hit = resp.hits().hits().getFirst();
                Object idVal = hit.source() != null ? hit.source().get(FIELD_WIKI_ID) : hit.id();
                if (idVal != null) {
                    return Optional.of(Long.parseLong(String.valueOf(idVal)));
                }
            }
            return Optional.empty();
        } catch (IOException | NumberFormatException ex) {
            log.warn("查询 ES kb_wiki_idx 查重失败: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void indexWikiPage(KbWikiPage page) {
        if (!properties.getEs().isEnabled() || page == null) {
            return;
        }
        String wikiIndex = properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getClient();
            ensureWikiIndex(client, wikiIndex);
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put(FIELD_WIKI_ID, page.getId());
            doc.put(FIELD_TENANT_ID, page.getTenantId());
            doc.put(FIELD_KB_ID, page.getKbId());
            doc.put(FIELD_TITLE, page.getTitle());
            doc.put(FIELD_ALIASES, page.getAliases());
            doc.put("summary", page.getSummary());
            doc.put(FIELD_ENTITY_IDS, page.getEntityIds());
            doc.put("version", page.getVersion());
            client.index(i -> i.index(wikiIndex).id(String.valueOf(page.getId())).document(doc));
        } catch (IOException ex) {
            throw new IllegalStateException("写入 ES kb_wiki_idx 失败: " + ex.getMessage(), ex);
        }
    }

    private boolean indexExists(ElasticsearchClient client, String index) throws IOException {
        return client.indices().exists(e -> e.index(index)).value();
    }

    private synchronized void ensureWikiIndex(ElasticsearchClient client, String index) throws IOException {
        if (indexExists(client, index)) {
            return;
        }
        client.indices().create(c -> c.index(index).mappings(m -> m
                .properties(FIELD_WIKI_ID, p -> p.long_(l -> l))
                .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                .properties(FIELD_KB_ID, p -> p.long_(l -> l))
                .properties(FIELD_TITLE, p -> p.text(t -> t))
                .properties(FIELD_ALIASES, p -> p.text(t -> t))
                .properties("summary", p -> p.text(t -> t))
                .properties(FIELD_ENTITY_IDS, p -> p.keyword(k -> k))
                .properties("version", p -> p.integer(i -> i))));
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
