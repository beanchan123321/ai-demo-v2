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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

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
    private static final String FIELD_TOPIC_KEY = "topic_key";
    private static final String FIELD_SCOPE_KEY = "scope_key";
    private static final String FIELD_ACL_MODE = "acl_mode";
    private static final String FIELD_ACL_ROLES = "acl_roles";
    private static final String FIELD_ORG_SCOPE = "org_scope";
    private static final String FIELD_ACL_USERS = "acl_users";

    private final IngestionProperties properties;
    private volatile ElasticsearchClient esClient;
    private final ReentrantLock wikiIndexLock = new ReentrantLock();
    private final Set<String> initializedIndexes = ConcurrentHashMap.newKeySet();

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
        indexWikiPageToIndex(properties.getEs().getWikiIndex(), page);
    }

    @Override
    public void ensureWikiIndex(String indexName) {
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(indexName)) {
            return;
        }
        try {
            ensureWikiIndex(getClient(), indexName.trim());
        } catch (IOException ex) {
            throw new IllegalStateException("初始化 ES Wiki 索引失败: index=" + indexName + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void indexWikiPageToIndex(String indexName, KbWikiPage page) {
        if (!properties.getEs().isEnabled() || page == null) {
            return;
        }
        String targetIndex = StringUtils.hasText(indexName) ? indexName.trim() : properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getClient();
            ensureWikiIndex(client, targetIndex);
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put(FIELD_WIKI_ID, page.getId());
            doc.put(FIELD_TENANT_ID, page.getTenantId());
            doc.put(FIELD_KB_ID, page.getKbId());
            doc.put(FIELD_TITLE, page.getTitle());
            doc.put(FIELD_ALIASES, page.getAliases());
            doc.put("summary", page.getSummary());
            doc.put(FIELD_ENTITY_IDS, page.getEntityIds());
            doc.put("governance_status", page.getGovernanceStatus() != null ? page.getGovernanceStatus() : "ACTIVE");
            doc.put("perm_bucket_hash", page.getPermBucketHash() != null ? page.getPermBucketHash() : "");
            doc.put("version", page.getVersion());
            doc.put(FIELD_TOPIC_KEY, page.getTopicKey() != null ? page.getTopicKey() : "");
            doc.put(FIELD_SCOPE_KEY, page.getScopeKey() != null ? page.getScopeKey() : "");
            doc.put(FIELD_ACL_MODE, "SPACE_INHERIT");
            doc.put(FIELD_ACL_ROLES, page.getAclRoles() != null ? page.getAclRoles() : "");
            doc.put(FIELD_ORG_SCOPE, page.getOrgScope() != null ? page.getOrgScope() : "");
            doc.put(FIELD_ACL_USERS, "");
            client.index(i -> i.index(targetIndex).id(String.valueOf(page.getId())).document(doc));
        } catch (IOException ex) {
            throw new IllegalStateException("写入 ES Wiki 索引失败: index=" + targetIndex + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void refreshIndex(String indexName) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String targetIndex = StringUtils.hasText(indexName) ? indexName.trim() : properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getClient();
            if (indexExists(client, targetIndex)) {
                client.indices().refresh(r -> r.index(targetIndex));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("刷新 ES Wiki 索引失败: index=" + targetIndex + ", err=" + ex.getMessage(), ex);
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
                throw new IllegalStateException("目标 Wiki 物理索引不存在，禁止切流: " + target);
            }
            Set<String> oldIndices;
            try {
                var resp = client.indices().getAlias(g -> g.name(alias));
                oldIndices = resp.aliases() != null ? resp.aliases().keySet() : Set.of();
            } catch (co.elastic.clients.elasticsearch._types.ElasticsearchException ex) {
                if (ex.status() == 404) {
                    oldIndices = Set.of();
                } else {
                    throw ex;
                }
            }
            final Set<String> toRemove = oldIndices;
            client.indices().updateAliases(u -> {
                for (String oldIdx : toRemove) {
                    if (!oldIdx.equals(target)) {
                        u.actions(a -> a.remove(r -> r.index(oldIdx).alias(alias)));
                    }
                }
                u.actions(a -> a.add(ad -> ad.index(target).alias(alias)));
                return u;
            });
            log.info("ES Wiki 别名原子切流完成: alias={}, newPhysicalIndex={}, removedOld={}", alias, target, toRemove);
        } catch (IOException ex) {
            throw new IllegalStateException("ES Wiki 别名切流失败: alias=" + alias + ", err=" + ex.getMessage(), ex);
        }
    }

    @Override
    public void deleteWikiPage(long tenantId, long wikiId) {
        if (!properties.getEs().isEnabled()) {
            return;
        }
        String wikiIndex = properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getClient();
            if (!indexExists(client, wikiIndex)) {
                return;
            }
            client.delete(d -> d.index(wikiIndex).id(String.valueOf(wikiId)));
        } catch (IOException ex) {
            log.warn("从 ES kb_wiki_idx 删除 Wiki 失败: wikiId={}, err={}", wikiId, ex.getMessage());
        }
    }

    private boolean indexExists(ElasticsearchClient client, String index) throws IOException {
        return client.indices().exists(e -> e.index(index)).value();
    }

    private void ensureWikiIndex(ElasticsearchClient client, String index) throws IOException {
        if (initializedIndexes.contains(index)) {
            return;
        }
        wikiIndexLock.lock();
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
                .properties(FIELD_WIKI_ID, p -> p.long_(l -> l))
                .properties(FIELD_TENANT_ID, p -> p.long_(l -> l))
                .properties(FIELD_KB_ID, p -> p.long_(l -> l))
                .properties(FIELD_TITLE, p -> p.text(t -> t
                        .fields("keyword", f -> f.keyword(k -> k))
                        .fields("code", f -> f.text(ct -> ct.analyzer("code_identifier_analyzer")))))
                .properties(FIELD_ALIASES, p -> p.text(t -> t
                        .fields("code", f -> f.text(ct -> ct.analyzer("code_identifier_analyzer")))))
                .properties("summary", p -> p.text(t -> t))
                .properties(FIELD_ENTITY_IDS, p -> p.keyword(k -> k))
                .properties("governance_status", p -> p.keyword(k -> k))
                .properties("perm_bucket_hash", p -> p.keyword(k -> k))
                .properties("version", p -> p.integer(i -> i))
                .properties(FIELD_TOPIC_KEY, p -> p.keyword(k -> k))
                .properties(FIELD_SCOPE_KEY, p -> p.text(t -> t.fields("keyword", f -> f.keyword(k -> k))))
                .properties(FIELD_ACL_MODE, p -> p.keyword(k -> k))
                .properties(FIELD_ACL_ROLES, p -> p.keyword(k -> k))
                .properties(FIELD_ORG_SCOPE, p -> p.keyword(k -> k))
                .properties(FIELD_ACL_USERS, p -> p.keyword(k -> k))));
            initializedIndexes.add(index);
        } finally {
            wikiIndexLock.unlock();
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
