package com.aidemo.api.kb.retrieval.store;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.pipeline.EmbeddingBlueGreenService;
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
import org.neo4j.driver.TransactionConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phase 2 多库检索实现（ES + Milvus + Neo4j，严格带 tenantId 与 aclRoles 前置过滤）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HybridRetrievalStoreClient implements RetrievalStoreClient {

    private static final Pattern CODE_TOKEN_PATTERN = Pattern.compile(
            "([A-Za-z0-9]+[-_][A-Za-z0-9_-]+|[A-Za-z]{2,}\\d{2,}[A-Za-z0-9-]*)");
    private static final String FIELD_TENANT_ID = "tenant_id";
    private static final String FIELD_KB_ID = "kb_id";
    private static final String FIELD_CATEGORY_ID = "category_id";
    private static final String FIELD_WINDOW_CONTENT = "window_content";
    private static final String FIELD_CHUNK_ID = "chunk_id";
    private static final String FIELD_DOC_ID = "doc_id";
    private static final String FIELD_WINDOW_START = "window_start";
    private static final String FIELD_WINDOW_END = "window_end";
    private static final String FIELD_VECTOR = "vector";
    private static final String FIELD_DOC_STATUS = "doc_status";
    private static final String FIELD_ORG_SCOPE = "org_scope";
    private static final String FIELD_VISIBLE_ROLES = "visible_roles";
    private static final String FIELD_ACL_MODE = "acl_mode";
    private static final String FIELD_BIZ_ENTITY = "biz_entity";
    private static final String FIELD_EFFECTIVE_DATE = "effective_date";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final int GRAPH_MAX_NODE_DEGREE = 50;
    private static final Duration GRAPH_QUERY_TIMEOUT = Duration.ofMillis(1500);

    private final IngestionProperties properties;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    public void setStringRedisTemplate(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }
    private volatile ElasticsearchClient esClient;
    private volatile MilvusClientV2 milvusClient;
    private volatile Driver neo4jDriver;

    @Override
    public List<RetrievalDtos.WikiHit> searchWiki(long tenantId,
                                                  Set<String> aclRoles,
                                                  Long kbId,
                                                  List<Long> categoryIds,
                                                  String query,
                                                  int topK) {
        return searchWiki(tenantId, aclRoles, kbId, null, categoryIds, query, topK);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<RetrievalDtos.WikiHit> searchWiki(long tenantId,
                                                  Set<String> aclRoles,
                                                  Long kbId,
                                                  List<Long> kbIds,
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
            filters.add(Query.of(q -> q.term(t -> t.field(FIELD_TENANT_ID).value(tenantId))));
            if (kbId != null) {
                filters.add(Query.of(q -> q.term(t -> t.field(FIELD_KB_ID).value(kbId))));
            } else if (kbIds != null && !kbIds.isEmpty()) {
                filters.add(Query.of(q -> q.terms(t -> t.field(FIELD_KB_ID).terms(v -> v.value(
                        kbIds.stream().map(FieldValue::of).toList())))));
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                filters.add(Query.of(q -> q.terms(t -> t.field(FIELD_CATEGORY_ID).terms(v -> v.value(
                        categoryIds.stream().map(FieldValue::of).toList())))));
            }

            SearchResponse<Map> resp = client.search(s -> s
                    .index(wikiIndex)
                    .size(topK)
                    .query(q -> q.bool(b -> b
                            .filter(filters)
                            .mustNot(mn -> mn.terms(t -> t.field("governance_status").terms(tv -> tv.value(List.of(
                                    co.elastic.clients.elasticsearch._types.FieldValue.of("STALE"),
                                    co.elastic.clients.elasticsearch._types.FieldValue.of("DRAFT"),
                                    co.elastic.clients.elasticsearch._types.FieldValue.of("ARCHIVED"))))))
                            .should(sh -> sh.match(m -> m.field("title").query(query).boost(3.0f)))
                            .should(sh -> sh.match(m -> m.field("aliases").query(query).boost(2.0f)))
                            .should(sh -> sh.match(m -> m.field("summary").query(query)))
                            .minimumShouldMatch("1"))), Map.class);

            double maxScore = resp.hits().maxScore() != null && resp.hits().maxScore() > 0
                    ? resp.hits().maxScore() : 1.0;
            return toWikiHits(resp.hits(), maxScore);
        } catch (IOException ex) {
            log.warn("检索 ES kb_wiki_idx 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /** ES 命中转 WikiHit（S1541：自 searchWiki 提取，语义不变） */
    private static List<RetrievalDtos.WikiHit> toWikiHits(co.elastic.clients.elasticsearch.core.search.HitsMetadata<Map> hitsMeta,
                                                          double maxScore) {
        List<RetrievalDtos.WikiHit> hits = new ArrayList<>();
        for (Hit<Map> hit : hitsMeta.hits()) {
            Map<String, Object> src = hit.source();
            if (src == null) {
                continue;
            }
            hits.add(toWikiHit(hit, src, maxScore));
        }
        return hits;
    }

    /** ES 命中转 WikiHit（保留原始 BM25 rawScore 与 topic_key/scope_key，废除自除伪归一化） */
    private static RetrievalDtos.WikiHit toWikiHit(Hit<Map> hit, Map<String, Object> src, double maxScore) {
        long wikiId = asLongStatic(src.get("wiki_id"), 0L);
        String title = String.valueOf(src.getOrDefault("title", ""));
        String summary = String.valueOf(src.getOrDefault("summary", ""));
        double rawScore = hit.score() != null ? hit.score() : 0.0;
        String topicKey = String.valueOf(src.getOrDefault("topic_key", ""));
        String scopeKey = String.valueOf(src.getOrDefault("scope_key", ""));
        return new RetrievalDtos.WikiHit(wikiId, title, summary, rawScore, topicKey, scopeKey);
    }

    /** BM25 查询前置过滤条件构建（强制 tenant_id + doc_status=ACTIVE + org_scope/visible_roles + 可选 biz_entity） */
    public static List<Query> buildChunkFilters(long tenantId, Long kbId, List<Long> kbIds,
                                         List<Long> categoryIds, List<Long> docIds,
                                         Set<String> aclRoles, RetrievalDtos.PreFilter preFilter) {
        List<Query> filters = new ArrayList<>();
        filters.add(Query.of(q -> q.term(t -> t.field(FIELD_TENANT_ID).value(tenantId))));
        filters.add(Query.of(q -> q.term(t -> t.field(FIELD_DOC_STATUS).value(STATUS_ACTIVE))));
        String nowIso = LocalDateTime.now().toString();
        filters.add(Query.of(q -> q.bool(eff -> eff
                .should(sh -> sh.bool(nb -> nb.mustNot(mn -> mn.exists(e -> e.field(FIELD_EFFECTIVE_DATE)))))
                .should(sh -> sh.term(t -> t.field(FIELD_EFFECTIVE_DATE).value("")))
                .should(sh -> sh.range(r -> r.term(tr -> tr.field(FIELD_EFFECTIVE_DATE).lte(nowIso))))
                .minimumShouldMatch("1"))));
        if (kbId != null) {
            filters.add(Query.of(q -> q.term(t -> t.field(FIELD_KB_ID).value(kbId))));
        } else if (kbIds != null && !kbIds.isEmpty()) {
            filters.add(Query.of(q -> q.terms(t -> t.field(FIELD_KB_ID).terms(v -> v.value(
                    kbIds.stream().map(FieldValue::of).toList())))));
        }
        if (categoryIds != null && !categoryIds.isEmpty()) {
            filters.add(Query.of(q -> q.terms(t -> t.field(FIELD_CATEGORY_ID).terms(v -> v.value(
                    categoryIds.stream().map(FieldValue::of).toList())))));
        }
        // 已废除 doc_id IN (...) 枚举，改用两层 ACL 标量下推（SPACE_INHERIT 继承空间权限；CUSTOM 校验角色/部门交集）
        Set<String> mergedRoles = mergeRoles(aclRoles, preFilter != null ? preFilter.visibleRoles() : null);
        boolean hasOrgScope = preFilter != null && preFilter.orgScope() != null && !preFilter.orgScope().isEmpty();
        if (!mergedRoles.isEmpty() || hasOrgScope) {
            List<Query> customChecks = new ArrayList<>();
            customChecks.add(Query.of(q -> q.term(t -> t.field(FIELD_ACL_MODE).value("CUSTOM"))));
            if (!mergedRoles.isEmpty()) {
                customChecks.add(Query.of(q -> q.bool(ab -> ab
                        .should(sh -> sh.term(t -> t.field("acl_roles").value("")))
                        .should(sh -> sh.terms(t -> t.field("acl_roles").terms(v -> v.value(
                                mergedRoles.stream().map(FieldValue::of).toList()))))
                        .should(sh -> sh.terms(t -> t.field(FIELD_VISIBLE_ROLES).terms(v -> v.value(
                                mergedRoles.stream().map(FieldValue::of).toList()))))
                        .minimumShouldMatch("1"))));
            }
            if (hasOrgScope) {
                customChecks.add(Query.of(q -> q.bool(ob -> ob
                        .should(sh -> sh.bool(nb -> nb.mustNot(mn -> mn.exists(e -> e.field(FIELD_ORG_SCOPE)))))
                        .should(sh -> sh.term(t -> t.field(FIELD_ORG_SCOPE).value("")))
                        .should(sh -> sh.terms(t -> t.field(FIELD_ORG_SCOPE).terms(v -> v.value(
                                preFilter.orgScope().stream().map(FieldValue::of).toList()))))
                        .minimumShouldMatch("1"))));
            }
            filters.add(Query.of(q -> q.bool(aclBool -> aclBool
                    .should(sh -> sh.term(t -> t.field(FIELD_ACL_MODE).value("SPACE_INHERIT")))
                    .should(sh -> sh.term(t -> t.field(FIELD_ACL_MODE).value("")))
                    .should(sh -> sh.bool(nb -> nb.mustNot(mn -> mn.exists(e -> e.field(FIELD_ACL_MODE)))))
                    .should(sh -> sh.bool(cb -> cb.must(customChecks)))
                    .minimumShouldMatch("1"))));
        }
        if (preFilter != null && StringUtils.hasText(preFilter.bizEntity())) {
            String entityVal = preFilter.bizEntity().trim();
            filters.add(Query.of(q -> q.term(t -> t.field(FIELD_BIZ_ENTITY).value(entityVal))));
        }
        if (preFilter != null && StringUtils.hasText(preFilter.scopeKey())) {
            String scopeVal = preFilter.scopeKey().trim();
            filters.add(Query.of(q -> q.term(t -> t.field("scope_key.keyword").value(scopeVal))));
        }
        return filters;
    }

    private static Set<String> mergeRoles(Set<String> aclRoles, Set<String> visibleRoles) {
        Set<String> merged = new java.util.LinkedHashSet<>();
        if (aclRoles != null) {
            aclRoles.stream().filter(StringUtils::hasText).map(String::trim).forEach(merged::add);
        }
        if (visibleRoles != null) {
            visibleRoles.stream().filter(StringUtils::hasText).map(String::trim).forEach(merged::add);
        }
        return merged;
    }

    /** ES 命中转 ChunkCandidate（含 section_path 供 WindowIntervalMerger 跨节分隔） */
    private static RetrievalDtos.ChunkCandidate toChunkCandidate(Hit<Map> hit) {
        Map<String, Object> src = hit.source();
        return new RetrievalDtos.ChunkCandidate(
                asLongStatic(src.get(FIELD_CHUNK_ID), 0L),
                asLongStatic(src.get(FIELD_DOC_ID), 0L),
                String.valueOf(src.getOrDefault("content", "")),
                String.valueOf(src.getOrDefault(FIELD_WINDOW_CONTENT, "")),
                asIntStatic(src.get(FIELD_WINDOW_START), 0),
                asIntStatic(src.get(FIELD_WINDOW_END), 0),
                hit.score() != null ? hit.score() : 0.0,
                String.valueOf(src.getOrDefault("section_path", ""))
        );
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
                      WHERE s.canonical_name IN $entities
                        AND COUNT { (s)-[:KB_REL {tenant_id: $tenantId}]-() } <= $maxDegree
                      RETURN s.canonical_name + ' -[' + r.relation_code + ']-> ' + t.canonical_name AS path
                      LIMIT 15
                      """
                    : """
                      MATCH (s:KbEntity {tenant_id: $tenantId})-[r1:KB_REL {tenant_id: $tenantId}]->(m:KbEntity)
                      WHERE s.canonical_name IN $entities
                        AND COUNT { (s)-[:KB_REL {tenant_id: $tenantId}]-() } <= $maxDegree
                        AND COUNT { (m)-[:KB_REL {tenant_id: $tenantId}]-() } <= $maxDegree
                      OPTIONAL MATCH (m)-[r2:KB_REL {tenant_id: $tenantId}]->(t:KbEntity)
                      RETURN CASE WHEN t IS NULL
                        THEN s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name
                        ELSE s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name + ' -[' + r2.relation_code + ']-> ' + t.canonical_name
                      END AS path
                      LIMIT 20
                      """;
            CypherSecurityValidator.validateReadOnly(cypher);
            TransactionConfig txConfig = TransactionConfig.builder().withTimeout(GRAPH_QUERY_TIMEOUT).build();
            return session.executeRead(
                    tx -> tx.run(cypher, Map.of("tenantId", tenantId, "entities", entities, "maxDegree", GRAPH_MAX_NODE_DEGREE))
                            .list(rec -> rec.get("path").asString()),
                    txConfig);
        } catch (Exception ex) {
            log.warn("查询 Neo4j 子图失败: {}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                         Set<String> aclRoles,
                                                         Long kbId,
                                                         List<Long> categoryIds,
                                                         String query,
                                                         int topK) {
        return searchBm25(tenantId, aclRoles, kbId, null, categoryIds, null, query, topK);
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                         Set<String> aclRoles,
                                                         Long kbId,
                                                         List<Long> kbIds,
                                                         List<Long> categoryIds,
                                                         List<Long> docIds,
                                                         String query,
                                                         int topK) {
        return searchBm25(tenantId, aclRoles, kbId, kbIds, categoryIds, docIds,
                RetrievalDtos.PreFilter.empty(), query, topK);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                         Set<String> aclRoles,
                                                         Long kbId,
                                                         List<Long> kbIds,
                                                         List<Long> categoryIds,
                                                         List<Long> docIds,
                                                         RetrievalDtos.PreFilter preFilter,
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
            Query bm25Query = buildBm25Query(tenantId, kbId, kbIds, categoryIds, docIds, aclRoles, preFilter, query);
            SearchResponse<Map> resp = client.search(s -> s
                    .index(chunkIndex)
                    .size(topK)
                    .query(bm25Query), Map.class);

            List<RetrievalDtos.ChunkCandidate> list = new ArrayList<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<String, Object> src = hit.source();
                if (src == null) {
                    continue;
                }
                list.add(toChunkCandidate(hit));
            }
            return list;
        } catch (IOException ex) {
            log.warn("检索 ES kb_chunk_idx 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /** 构建 BM25 查询 DSL：保留两层 ACL 过滤，纳入 section_path/scope_key 提权，并对编码/型号叠加 .code/.keyword 精确提权。 */
    public static Query buildBm25Query(long tenantId, Long kbId, List<Long> kbIds, List<Long> categoryIds,
                                     List<Long> docIds, Set<String> aclRoles, RetrievalDtos.PreFilter preFilter,
                                     String query) {
        List<Query> filters = buildChunkFilters(tenantId, kbId, kbIds, categoryIds, docIds, aclRoles, preFilter);
        float titleBoost = preFilter != null && preFilter.titleBoostOnFallback() ? 5.0f : 3.0f;
        float tagsBoost = preFilter != null && preFilter.titleBoostOnFallback() ? 4.0f : 3.0f;
        List<String> codeTokens = extractCodeTokens(query);

        return Query.of(q -> q.bool(b -> {
            b.filter(filters)
                    .should(sh -> sh.match(m -> m.field("title").query(query).boost(titleBoost)))
                    .should(sh -> sh.match(m -> m.field("tags").query(query).boost(tagsBoost)))
                    .should(sh -> sh.match(m -> m.field("section_path").query(query).boost(2.5f)))
                    .should(sh -> sh.match(m -> m.field("scope_key").query(query).boost(2.5f)))
                    .should(sh -> sh.match(m -> m.field("content").query(query).boost(2.0f)))
                    .should(sh -> sh.match(m -> m.field(FIELD_WINDOW_CONTENT).query(query)));
            for (String code : codeTokens) {
                b.should(sh -> sh.match(m -> m.field("title.code").query(code).boost(6.0f)))
                        .should(sh -> sh.matchPhrase(m -> m.field("content.code").query(code).boost(5.0f)))
                        .should(sh -> sh.term(t -> t.field("scope_key.keyword").value(code).boost(6.0f)))
                        .should(sh -> sh.prefix(p -> p.field("scope_key.keyword").value(code).boost(4.0f)));
            }
            return b.minimumShouldMatch("1");
        }));
    }

    public static List<String> extractCodeTokens(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        Matcher matcher = CODE_TOKEN_PATTERN.matcher(query);
        while (matcher.find()) {
            String token = matcher.group(1);
            if (!tokens.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                           Set<String> aclRoles,
                                                           Long kbId,
                                                           List<Long> categoryIds,
                                                           float[] queryVector,
                                                           int topK) {
        return searchVector(tenantId, aclRoles, kbId, null, categoryIds, null, queryVector, topK);
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                           Set<String> aclRoles,
                                                           Long kbId,
                                                           List<Long> kbIds,
                                                           List<Long> categoryIds,
                                                           List<Long> docIds,
                                                           float[] queryVector,
                                                           int topK) {
        return searchVector(tenantId, aclRoles, kbId, kbIds, categoryIds, docIds,
                RetrievalDtos.PreFilter.empty(), queryVector, topK);
    }

    @Override
    public List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                           Set<String> aclRoles,
                                                           Long kbId,
                                                           List<Long> kbIds,
                                                           List<Long> categoryIds,
                                                           List<Long> docIds,
                                                           RetrievalDtos.PreFilter preFilter,
                                                           float[] queryVector,
                                                           int topK) {
        requireTenant(tenantId);
        if (!properties.getMilvus().isEnabled() || queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        String collection = resolveActiveCollection();
        String activeModelVersion = resolveActiveModelVersion();
        try {
            MilvusClientV2 milvus = getMilvusClient();
            if (!Boolean.TRUE.equals(milvus.hasCollection(HasCollectionReq.builder().collectionName(collection).build()))) {
                return List.of();
            }
            String filter = buildMilvusFilter(
                    tenantId, kbId, kbIds, categoryIds, docIds, aclRoles, preFilter, activeModelVersion);

            SearchResp resp = milvus.search(SearchReq.builder()
                    .collectionName(collection)
                    .annsField(FIELD_VECTOR)
                    .data(List.of(new FloatVec(queryVector)))
                    .filter(filter)
                    .topK(topK)
                    .outputFields(List.of(FIELD_CHUNK_ID, FIELD_DOC_ID, FIELD_WINDOW_CONTENT, FIELD_WINDOW_START, FIELD_WINDOW_END))
                    .build());

            return toVectorCandidates(resp);
        } catch (Exception ex) {
            log.warn("检索 Milvus kb_chunk_vec 失败: {}", ex.getMessage());
            return List.of();
        }
    }

    private String resolveActiveCollection() {
        if (stringRedisTemplate != null) {
            try {
                String remote = stringRedisTemplate.opsForValue().get(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_COLLECTION);
                if (StringUtils.hasText(remote)) {
                    return remote.trim();
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 蓝绿激活集合失败，降级本地配置: err={}", ex.getMessage());
            }
        }
        return properties.getMilvus().getCollection();
    }

    private String resolveActiveModelVersion() {
        if (stringRedisTemplate != null) {
            try {
                String remote = stringRedisTemplate.opsForValue().get(EmbeddingBlueGreenService.REDIS_KEY_ACTIVE_MODEL_VERSION);
                if (StringUtils.hasText(remote)) {
                    return remote.trim();
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 蓝绿激活模型版本失败，降级本地配置: err={}", ex.getMessage());
            }
        }
        return properties.getMilvus().getActiveModelVersion();
    }

    /** 构建 Milvus 标量前置硬过滤表达式（强制 tenant_id + doc_status=ACTIVE + org_scope/visible_roles + 可选 biz_entity） */
    public static String buildMilvusFilter(long tenantId, Long kbId, List<Long> kbIds, List<Long> categoryIds,
                                    List<Long> docIds, Set<String> aclRoles, RetrievalDtos.PreFilter preFilter) {
        return buildMilvusFilter(tenantId, kbId, kbIds, categoryIds, docIds, aclRoles, preFilter, null);
    }

    /** 构建 Milvus 标量前置硬过滤表达式（含 embedding_model_version 隔离防跨模型向量混检）。 */
    public static String buildMilvusFilter(long tenantId, Long kbId, List<Long> kbIds, List<Long> categoryIds,
                                    List<Long> docIds, Set<String> aclRoles, RetrievalDtos.PreFilter preFilter,
                                    String activeModelVersion) {
        String nowIso = LocalDateTime.now().toString();
        StringBuilder filter = new StringBuilder("tenant_id == ").append(tenantId)
                .append(" && doc_status == \"").append(STATUS_ACTIVE).append("\"")
                .append(" && (effective_date == \"\" || effective_date <= \"").append(nowIso).append("\")");
        if (StringUtils.hasText(activeModelVersion)) {
            filter.append(" && embedding_model_version == \"").append(escapeMilvusStr(activeModelVersion.trim())).append("\"");
        }
        if (kbId != null) {
            filter.append(" && kb_id == ").append(kbId);
        } else if (kbIds != null && !kbIds.isEmpty()) {
            filter.append(" && kb_id in ").append(kbIds);
        }
        if (categoryIds != null && !categoryIds.isEmpty()) {
            filter.append(" && category_id in ").append(categoryIds);
        }
        // 已废除 doc_id in [...] 枚举，改用两层 ACL 标量下推
        Set<String> mergedRoles = mergeRoles(aclRoles, preFilter != null ? preFilter.visibleRoles() : null);
        boolean hasOrgScope = preFilter != null && preFilter.orgScope() != null && !preFilter.orgScope().isEmpty();
        if (!mergedRoles.isEmpty() || hasOrgScope) {
            filter.append(" && (acl_mode == \"SPACE_INHERIT\" || acl_mode == \"\" || (acl_mode == \"CUSTOM\"");
            if (!mergedRoles.isEmpty()) {
                filter.append(buildAclRoleFilter(mergedRoles));
            }
            if (hasOrgScope) {
                filter.append(buildOrgScopeFilter(preFilter.orgScope()));
            }
            filter.append("))");
        }
        if (preFilter != null && StringUtils.hasText(preFilter.bizEntity())) {
            filter.append(" && biz_entity == \"").append(escapeMilvusStr(preFilter.bizEntity().trim())).append("\"");
        }
        if (preFilter != null && StringUtils.hasText(preFilter.scopeKey())) {
            filter.append(" && scope_key == \"").append(escapeMilvusStr(preFilter.scopeKey().trim())).append("\"");
        }
        return filter.toString();
    }

    private static String buildOrgScopeFilter(Set<String> orgScope) {
        StringBuilder orgExpr = new StringBuilder(" && (org_scope == \"\"");
        for (String org : orgScope) {
            if (StringUtils.hasText(org)) {
                orgExpr.append(" || org_scope like \"%").append(escapeMilvusStr(org.trim())).append("%\"");
            }
        }
        orgExpr.append(")");
        return orgExpr.toString();
    }

    private static String escapeMilvusStr(String raw) {
        return raw.replace("\\", "").replace("\"", "");
    }

    /** Milvus ACL 角色过滤表达式（S3776：自 searchVector 提取，语义不变） */
    private static List<RetrievalDtos.ChunkCandidate> toVectorCandidates(SearchResp resp) {
        List<RetrievalDtos.ChunkCandidate> result = new ArrayList<>();
        if (resp.getSearchResults() == null || resp.getSearchResults().isEmpty()) {
            return result;
        }
        for (SearchResp.SearchResult r : resp.getSearchResults().getFirst()) {
            result.add(toVectorCandidate(r));
        }
        return result;
    }

    /** Milvus 单命中转 ChunkCandidate（S1541：自 searchVector 提取，语义不变） */
    private static RetrievalDtos.ChunkCandidate toVectorCandidate(SearchResp.SearchResult r) {
        Map<String, Object> entity = r.getEntity();
        return new RetrievalDtos.ChunkCandidate(
                asLongStatic(entity.get(FIELD_CHUNK_ID), 0L),
                asLongStatic(entity.get(FIELD_DOC_ID), 0L),
                "",
                String.valueOf(entity.getOrDefault(FIELD_WINDOW_CONTENT, "")),
                asIntStatic(entity.get(FIELD_WINDOW_START), 0),
                asIntStatic(entity.get(FIELD_WINDOW_END), 0),
                r.getScore() != null ? r.getScore() : 0.0);
    }

    /** Milvus ACL 角色过滤表达式（同时兼容 acl_roles 与 visible_roles 标量字段） */
    private static String buildAclRoleFilter(Set<String> aclRoles) {
        StringBuilder roleExpr = new StringBuilder(" && (acl_roles == \"\" || visible_roles == \"\"");
        for (String role : aclRoles) {
            if (StringUtils.hasText(role)) {
                String safeRole = escapeMilvusStr(role.trim());
                roleExpr.append(" || acl_roles like \"%").append(safeRole).append("%\"")
                        .append(" || visible_roles like \"%").append(safeRole).append("%\"");
            }
        }
        roleExpr.append(")");
        return roleExpr.toString();
    }

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(401, "缺少有效租户上下文，拒绝访问知识库");
        }
    }

    private static long asLongStatic(Object val, long fallback) {
        if (val instanceof Number n) return n.longValue();
        if (val != null) {
            try { return Long.parseLong(String.valueOf(val)); } catch (NumberFormatException ignored) { return fallback; }
        }
        return fallback;
    }

    private static int asIntStatic(Object val, int fallback) {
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
        if (esClient != null) {
            esClient.close();
        }
        if (milvusClient != null) {
            milvusClient.close();
        }
        if (neo4jDriver != null) {
            neo4jDriver.close();
        }
    }
}
