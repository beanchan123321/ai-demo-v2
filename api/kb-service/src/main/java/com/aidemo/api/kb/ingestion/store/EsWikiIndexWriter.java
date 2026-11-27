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
                            .filter(f -> f.term(t -> t.field("tenant_id").value(tenantId)))
                            .filter(f -> f.term(t -> t.field("kb_id").value(kbId)))
                            .should(sh -> sh.match(m -> m.field("title").query(queryText)))
                            .should(sh -> sh.match(m -> m.field("aliases").query(queryText)))
                            .should(sh -> sh.terms(t -> t.field("entity_ids").terms(v -> v.value(
                                    terms.stream().map(co.elastic.clients.elasticsearch._types.FieldValue::of).toList()))))
                            .minimumShouldMatch("1"))), Map.class);

            if (!resp.hits().hits().isEmpty()) {
                Hit<Map> hit = resp.hits().hits().getFirst();
                Object idVal = hit.source() != null ? hit.source().get("wiki_id") : hit.id();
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
            doc.put("wiki_id", page.getId());
            doc.put("tenant_id", page.getTenantId());
            doc.put("kb_id", page.getKbId());
            doc.put("title", page.getTitle());
            doc.put("aliases", page.getAliases());
            doc.put("summary", page.getSummary());
            doc.put("entity_ids", page.getEntityIds());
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
                .properties("wiki_id", p -> p.long_(l -> l))
                .properties("tenant_id", p -> p.long_(l -> l))
                .properties("kb_id", p -> p.long_(l -> l))
                .properties("title", p -> p.text(t -> t))
                .properties("aliases", p -> p.text(t -> t))
                .properties("summary", p -> p.text(t -> t))
                .properties("entity_ids", p -> p.keyword(k -> k))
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
