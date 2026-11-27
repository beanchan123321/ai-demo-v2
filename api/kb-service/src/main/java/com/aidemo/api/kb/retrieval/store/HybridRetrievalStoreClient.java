package com.aidemo.api.kb.retrieval.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.security.CypherSecurityValidator;
import com.aidemo.common.exception.BusinessException;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 2 多库检索实现（ES + Milvus + Neo4j，严格带 tenantId 与 aclRoles 前置过滤）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HybridRetrievalStoreClient implements RetrievalStoreClient {

    private final IngestionProperties properties;
    private volatile ElasticsearchClient esClient;
    private volatile MilvusClientV2 milvusClient;
    private volatile Driver neo4jDriver;

    @Override
    @SuppressWarnings("unchecked")
    public List<RetrievalDtos.WikiHit> searchWiki(long tenantId,
                                                  Set<String> aclRoles,
                                                  Long kbId,
                                                  List<Long> categoryIds,
                                                  String query,
                                                  int topK) {
        requireTenant(tenantId);
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(query)) {
            return List.of();
        }
        String wikiIndex = properties.getEs().getWikiIndex();
        try {
            ElasticsearchClient client = getEsClient();
            if (!client.indices().exists(e -> e.index(wikiIndex)).value()) {
                return List.of();
            }
            List<Query> filters = new ArrayList<>();
            filters.add(Query.of(q -> q.term(t -> t.field("tenant_id").value(tenantId))));
            if (kbId != null) {
                filters.add(Query.of(q -> q.term(t -> t.field("kb_id").value(kbId))));
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                filters.add(Query.of(q -> q.terms(t -> t.field("category_id").terms(v -> v.value(
                        categoryIds.stream().map(FieldValue::of).toList())))));
            }

            SearchResponse<Map> resp = client.search(s -> s
                    .index(wikiIndex)
                    .size(topK)
                    .query(q -> q.bool(b -> b
                            .filter(filters)
                            .should(sh -> sh.match(m -> m.field("title").query(query).boost(3.0f)))
                            .should(sh -> sh.match(m -> m.field("aliases").query(query).boost(2.0f)))
                            .should(sh -> sh.match(m -> m.field("summary").query(query)))
                            .minimumShouldMatch("1"))), Map.class);

            double maxScore = resp.hits().maxScore() != null && resp.hits().maxScore() > 0
                    ? resp.hits().maxScore() : 1.0;
            List<RetrievalDtos.WikiHit> hits = new ArrayList<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<String, Object> src = hit.source();
                if (src == null) {
                    continue;
                }
                long wikiId = asLong(src.get("wiki_id"), 0L);
                String title = String.valueOf(src.getOrDefault("title", ""));
                String summary = String.valueOf(src.getOrDefault("summary", ""));
                double rawScore = hit.score() != null ? hit.score() : 0.0;
                double normalized = Math.min(1.0, rawScore / Math.max(maxScore, 5.0));
                hits.add(new RetrievalDtos.WikiHit(wikiId, title, summary, normalized));
            }
            return hits;
        } catch (IOException ex) {
            log.warn("检索 ES kb_wiki_idx 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<String> queryGraphPaths(long tenantId, List<String> entities, int maxHops) {
        requireTenant(tenantId);
        if (!properties.getNeo4j().isEnabled() || entities == null || entities.isEmpty()) {
            return List.of();
        }
        try (Session session = getNeo4jDriver().session()) {
            int hops = Math.max(1, Math.min(maxHops, CypherSecurityValidator.MAX_HOPS));
            String cypher = hops == 1
                    ? """
                      MATCH (s:KbEntity {tenant_id: $tenantId})-[r:KB_REL {tenant_id: $tenantId}]->(t:KbEntity)
                      WHERE s.canonical_name IN $entities OR t.canonical_name IN $entities
                      RETURN s.canonical_name + ' -[' + r.relation_code + ']-> ' + t.canonical_name AS path
                      LIMIT 15
                      """
                    : """
                      MATCH (s:KbEntity {tenant_id: $tenantId})-[r1:KB_REL {tenant_id: $tenantId}]->(m:KbEntity)
                      WHERE s.canonical_name IN $entities OR m.canonical_name IN $entities
                      OPTIONAL MATCH (m)-[r2:KB_REL {tenant_id: $tenantId}]->(t:KbEntity)
                      RETURN CASE WHEN t IS NULL
                        THEN s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name
                        ELSE s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name + ' -[' + r2.relation_code + ']-> ' + t.canonical_name
                      END AS path
                      LIMIT 20
                      """;
            CypherSecurityValidator.validateReadOnly(cypher);
            return session.executeRead(tx -> tx.run(cypher, Map.of("tenantId", tenantId, "entities", entities))
                    .list(rec -> rec.get("path").asString()));
        } catch (Exception ex) {
            log.warn("查询 Neo4j 子图失败: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                         Set<String> aclRoles,
                                                         Long kbId,
                                                         List<Long> categoryIds,
                                                         String query,
                                                         int topK) {
        requireTenant(tenantId);
        if (!properties.getEs().isEnabled() || !StringUtils.hasText(query)) {
            return List.of();
        }
        String chunkIndex = properties.getEs().getChunkIndex();
        try {
            ElasticsearchClient client = getEsClient();
            if (!client.indices().exists(e -> e.index(chunkIndex)).value()) {
                return List.of();
            }
            List<Query> filters = new ArrayList<>();
            filters.add(Query.of(q -> q.term(t -> t.field("tenant_id").value(tenantId))));
            if (kbId != null) {
                filters.add(Query.of(q -> q.term(t -> t.field("kb_id").value(kbId))));
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                filters.add(Query.of(q -> q.terms(t -> t.field("category_id").terms(v -> v.value(
                        categoryIds.stream().map(FieldValue::of).toList())))));
            }
            if (aclRoles != null && !aclRoles.isEmpty()) {
                filters.add(Query.of(q -> q.bool(ab -> ab
                        .should(sh -> sh.term(t -> t.field("acl_roles").value("")))
                        .should(sh -> sh.terms(t -> t.field("acl_roles").terms(v -> v.value(
                                aclRoles.stream().map(FieldValue::of).toList()))))
                        .minimumShouldMatch("1"))));
            }

            SearchResponse<Map> resp = client.search(s -> s
                    .index(chunkIndex)
                    .size(topK)
                    .query(q -> q.bool(b -> b
                            .filter(filters)
                            .should(sh -> sh.match(m -> m.field("content").query(query).boost(2.0f)))
                            .should(sh -> sh.match(m -> m.field("window_content").query(query)))
                            .minimumShouldMatch("1"))), Map.class);

            List<RetrievalDtos.ChunkCandidate> list = new ArrayList<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<String, Object> src = hit.source();
                if (src == null) {
                    continue;
                }
                list.add(new RetrievalDtos.ChunkCandidate(
                        asLong(src.get("chunk_id"), 0L),
                        asLong(src.get("doc_id"), 0L),
                        String.valueOf(src.getOrDefault("content", "")),
                        String.valueOf(src.getOrDefault("window_content", "")),
                        asInt(src.get("window_start"), 0),
                        asInt(src.get("window_end"), 0),
                        hit.score() != null ? hit.score() : 0.0
                ));
            }
            return list;
        } catch (IOException ex) {
            log.warn("检索 ES kb_chunk_idx 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                           Set<String> aclRoles,
                                                           Long kbId,
                                                           List<Long> categoryIds,
                                                           float[] queryVector,
                                                           int topK) {
        requireTenant(tenantId);
        if (!properties.getMilvus().isEnabled() || queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        String collection = properties.getMilvus().getCollection();
        try {
            MilvusClientV2 milvus = getMilvusClient();
            if (!Boolean.TRUE.equals(milvus.hasCollection(HasCollectionReq.builder().collectionName(collection).build()))) {
                return List.of();
            }
            StringBuilder filter = new StringBuilder("tenant_id == ").append(tenantId);
            if (kbId != null) {
                filter.append(" && kb_id == ").append(kbId);
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                filter.append(" && category_id in ").append(categoryIds);
            }
            if (aclRoles != null && !aclRoles.isEmpty()) {
                StringBuilder roleExpr = new StringBuilder(" && (acl_roles == \"\"");
                for (String role : aclRoles) {
                    if (StringUtils.hasText(role)) {
                        roleExpr.append(" || acl_roles like \"%").append(role.replace("\"", "")).append("%\"");
                    }
                }
                roleExpr.append(")");
                filter.append(roleExpr);
            }

            SearchResp resp = milvus.search(SearchReq.builder()
                    .collectionName(collection)
                    .annsField("vector")
                    .data(List.of(new FloatVec(queryVector)))
                    .filter(filter.toString())
                    .topK(topK)
                    .outputFields(List.of("chunk_id", "doc_id", "window_content", "window_start", "window_end"))
                    .build());

            List<RetrievalDtos.ChunkCandidate> result = new ArrayList<>();
            if (resp.getSearchResults() != null && !resp.getSearchResults().isEmpty()) {
                for (SearchResp.SearchResult r : resp.getSearchResults().getFirst()) {
                    Map<String, Object> entity = r.getEntity();
                    result.add(new RetrievalDtos.ChunkCandidate(
                            asLong(entity.get("chunk_id"), 0L),
                            asLong(entity.get("doc_id"), 0L),
                            "",
                            String.valueOf(entity.getOrDefault("window_content", "")),
                            asInt(entity.get("window_start"), 0),
                            asInt(entity.get("window_end"), 0),
                            r.getScore() != null ? r.getScore() : 0.0
                    ));
                }
            }
            return result;
        } catch (Exception ex) {
            log.warn("检索 Milvus kb_chunk_vec 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(401, "缺少有效租户上下文，拒绝访问知识库");
        }
    }

    private long asLong(Object val, long fallback) {
        if (val instanceof Number n) return n.longValue();
        if (val != null) {
            try { return Long.parseLong(String.valueOf(val)); } catch (NumberFormatException ignored) { return fallback; }
        }
        return fallback;
    }

    private int asInt(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        if (val != null) {
            try { return Integer.parseInt(String.valueOf(val)); } catch (NumberFormatException ignored) { return fallback; }
        }
        return fallback;
    }

    private ElasticsearchClient getEsClient() {
        if (esClient == null) {
            synchronized (this) {
                if (esClient == null) {
                    List<URI> uris = Arrays.stream(properties.getEs().getUris().split(","))
                            .map(String::trim).filter(StringUtils::hasText).map(URI::create).toList();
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

    private MilvusClientV2 getMilvusClient() {
        if (milvusClient == null) {
            synchronized (this) {
                if (milvusClient == null) {
                    ConnectConfig.ConnectConfigBuilder builder = ConnectConfig.builder()
                            .uri(properties.getMilvus().getUri());
                    if (StringUtils.hasText(properties.getMilvus().getToken())) {
                        builder.token(properties.getMilvus().getToken());
                    }
                    milvusClient = new MilvusClientV2(builder.build());
                }
            }
        }
        return milvusClient;
    }

    private Driver getNeo4jDriver() {
        if (neo4jDriver == null) {
            synchronized (this) {
                if (neo4jDriver == null) {
                    IngestionProperties.Neo4j cfg = properties.getNeo4j();
                    neo4jDriver = GraphDatabase.driver(cfg.getUri(),
                            AuthTokens.basic(cfg.getUsername(), cfg.getPassword() != null ? cfg.getPassword() : ""));
                }
            }
        }
        return neo4jDriver;
    }

    @PreDestroy
    public void close() throws IOException {
        if (esClient != null) esClient.close();
        if (milvusClient != null) milvusClient.close();
        if (neo4jDriver != null) neo4jDriver.close();
    }
}
