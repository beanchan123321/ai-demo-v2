package com.aidemo.api.kb.internal.semantic;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 语义层专用 Milvus + ES 混合索引与检索服务。
 *
 * <p>严格隔离于 {@code sem_meta_vec}（Milvus Collection）与 {@code sem_meta_idx}（ES Index），
 * 不触碰、不污染知识库 {@code kb_chunk_*} / {@code kb_wiki_*} 检索通道。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticLayerStoreService {

    private static final int DEFAULT_RRF_K = 60;
    private static final int DEFAULT_TOP_K = 10;
    private static final Set<String> ALLOWED_DOC_TYPES = Set.of("MODEL", "DIMENSION", "METRIC");
    private static final Pattern SAFE_DOC_ID = Pattern.compile("^[A-Za-z0-9:_-]{1,128}$");

    private final IngestionProperties properties;
    private final AiGatewayClient aiGatewayClient;

    @Value("${kb.semantic.milvus-min-score:0.55}")
    private double milvusMinScore = 0.55;

    @Value("${kb.semantic.es-min-score:0.5}")
    private double esMinScore = 0.5;

    private final Object esIndexLock = new Object();
    private final Object milvusCollectionLock = new Object();
    private volatile MilvusClientV2 milvusClient;
    private volatile ElasticsearchClient esClient;

    public int upsert(long tenantId, List<SemanticIndexDtos.SemanticDoc> docs) {
        if (docs == null || docs.isEmpty()) {
            return 0;
        }
        validateDocs(docs);
        int synced = 0;
        if (properties.getEs().isEnabled()) {
            upsertEs(docs);
            synced = docs.size();
        }
        if (properties.getMilvus().isEnabled()) {
            upsertMilvus(tenantId, docs);
            synced = docs.size();
        }
        log.info("[SemanticStore] 批量 Upsert 完成: collection={}, index={}, count={}",
                SemanticIndexDtos.MILVUS_COLLECTION, SemanticIndexDtos.ES_INDEX, synced);
        return synced;
    }

    public int delete(List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return 0;
        }
        validateDocIds(docIds);
        if (properties.getEs().isEnabled()) {
            deleteEs(docIds);
        }
        if (properties.getMilvus().isEnabled()) {
            deleteMilvus(docIds);
        }
        log.info("[SemanticStore] 批量 Delete 完成: collection={}, index={}, count={}",
                SemanticIndexDtos.MILVUS_COLLECTION, SemanticIndexDtos.ES_INDEX, docIds.size());
        return docIds.size();
    }

    public SemanticIndexDtos.SearchResp search(long tenantId, SemanticIndexDtos.SearchReq req) {
        List<String> validDocTypes = validateDocTypes(req.docTypes());
        int topK = req.topK() != null && req.topK() > 0 ? req.topK() : DEFAULT_TOP_K;
        List<SemanticIndexDtos.SearchHit> esHits = List.of();
        List<SemanticIndexDtos.SearchHit> milvusHits = List.of();
        boolean degraded = false;

        if (properties.getEs().isEnabled()) {
            try {
                esHits = searchEs(req.query(), validDocTypes, topK);
            } catch (Exception ex) {
                degraded = true;
                log.warn("[SemanticStore] ES 检索降级: query={}, err={}", req.query(), ex.getMessage());
            }
        }
        if (properties.getMilvus().isEnabled()) {
            try {
                milvusHits = searchMilvus(tenantId, req.query(), validDocTypes, topK);
            } catch (Exception ex) {
                degraded = true;
                log.warn("[SemanticStore] Milvus 检索降级: query={}, err={}", req.query(), ex.getMessage());
            }
        }
        List<SemanticIndexDtos.SearchHit> fused = fuseRrf(esHits, milvusHits, topK);
        return new SemanticIndexDtos.SearchResp(
                SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER,
                SemanticIndexDtos.MILVUS_COLLECTION,
                SemanticIndexDtos.ES_INDEX,
                fused,
                degraded);
    }

    // -------------------------------------------------------------------------
    // RRF Fusion
    // -------------------------------------------------------------------------

    static List<SemanticIndexDtos.SearchHit> fuseRrf(
            List<SemanticIndexDtos.SearchHit> esHits,
            List<SemanticIndexDtos.SearchHit> milvusHits,
            int topK) {
        int rrfK = DEFAULT_RRF_K;
        Map<String, double[]> scoreMap = new LinkedHashMap<>();
        Map<String, SemanticIndexDtos.SearchHit> metaMap = new LinkedHashMap<>();

        for (int i = 0; i < esHits.size(); i++) {
            SemanticIndexDtos.SearchHit h = esHits.get(i);
            scoreMap.computeIfAbsent(h.docId(), k -> new double[]{0.0})[0] += 1.0 / (rrfK + i + 1);
            metaMap.putIfAbsent(h.docId(), h);
        }
        for (int i = 0; i < milvusHits.size(); i++) {
            SemanticIndexDtos.SearchHit h = milvusHits.get(i);
            scoreMap.computeIfAbsent(h.docId(), k -> new double[]{0.0})[0] += 1.0 / (rrfK + i + 1);
            metaMap.putIfAbsent(h.docId(), h);
        }

        List<SemanticIndexDtos.SearchHit> result = new ArrayList<>(metaMap.size());
        for (Map.Entry<String, double[]> entry : scoreMap.entrySet()) {
            SemanticIndexDtos.SearchHit base = metaMap.get(entry.getKey());
            result.add(new SemanticIndexDtos.SearchHit(
                    base.docId(), base.docType(), base.code(), base.modelId(), base.name(),
                    entry.getValue()[0], "RRF"));
        }
        result.sort(Comparator.comparingDouble(SemanticIndexDtos.SearchHit::score).reversed());
        return result.size() > topK ? result.subList(0, topK) : result;
    }

    // -------------------------------------------------------------------------
    // ES Operations (sem_meta_idx)
    // -------------------------------------------------------------------------

    private void upsertEs(List<SemanticIndexDtos.SemanticDoc> docs) {
        try {
            ElasticsearchClient client = getEsClient();
            ensureEsIndex(client);
            BulkRequest.Builder bulk = new BulkRequest.Builder().refresh(Refresh.WaitFor);
            for (SemanticIndexDtos.SemanticDoc doc : docs) {
                Map<String, Object> source = new HashMap<>();
                source.put("doc_id", doc.docId());
                source.put("doc_type", doc.docType());
                source.put("code", doc.code());
                source.put("model_id", doc.modelId());
                source.put("name", doc.name());
                source.put("text", buildCompositeText(doc));
                source.put("synonyms", doc.synonyms() != null ? doc.synonyms() : List.of());
                source.put("enum_values", doc.enumValues() != null ? doc.enumValues() : List.of());
                source.put("formula_desc", doc.formulaDesc());
                source.put("status", doc.status() != null ? doc.status() : "ACTIVE");
                bulk.operations(op -> op.index(idx -> idx
                        .index(SemanticIndexDtos.ES_INDEX)
                        .id(doc.docId())
                        .document(source)));
            }
            BulkResponse bulkResp = client.bulk(bulk.build());
            assertBulkSuccess(bulkResp, "upsert");
        } catch (Exception ex) {
            log.error("[SemanticStore] ES upsert 失败: index={}", SemanticIndexDtos.ES_INDEX, ex);
            throw new IllegalStateException("语义层 ES 写入失败: " + ex.getMessage(), ex);
        }
    }

    private void deleteEs(List<String> docIds) {
        try {
            ElasticsearchClient client = getEsClient();
            boolean exists = client.indices().exists(e -> e.index(SemanticIndexDtos.ES_INDEX)).value();
            if (!exists) {
                return;
            }
            BulkRequest.Builder bulk = new BulkRequest.Builder().refresh(Refresh.WaitFor);
            for (String docId : docIds) {
                bulk.operations(op -> op.delete(del -> del
                        .index(SemanticIndexDtos.ES_INDEX)
                        .id(docId)));
            }
            BulkResponse bulkResp = client.bulk(bulk.build());
            assertBulkSuccess(bulkResp, "delete");
        } catch (Exception ex) {
            log.error("[SemanticStore] ES delete 失败: index={}, err={}", SemanticIndexDtos.ES_INDEX, ex.getMessage(), ex);
            throw new IllegalStateException("语义层 ES 删除失败: " + ex.getMessage(), ex);
        }
    }

    @SuppressWarnings("unchecked")
    private List<SemanticIndexDtos.SearchHit> searchEs(String query, List<String> docTypes, int topK) throws Exception {
        ElasticsearchClient client = getEsClient();
        boolean exists = client.indices().exists(e -> e.index(SemanticIndexDtos.ES_INDEX)).value();
        if (!exists) {
            return List.of();
        }
        SearchResponse<Map> resp = client.search(s -> s
                .index(SemanticIndexDtos.ES_INDEX)
                .size(topK)
                .timeout("5s")
                .query(q -> q.bool(b -> {
                    b.must(m -> m.multiMatch(mm -> mm
                            .query(query)
                            .fields("name^3", "code^3", "synonyms^2", "enum_values^2", "text", "formula_desc")));
                    if (docTypes != null && !docTypes.isEmpty()) {
                        List<FieldValue> vals = docTypes.stream().map(FieldValue::of).toList();
                        b.filter(f -> f.terms(t -> t.field("doc_type").terms(tv -> tv.value(vals))));
                    }
                    return b;
                })), Map.class);

        List<SemanticIndexDtos.SearchHit> hits = new ArrayList<>();
        for (Hit<Map> hit : resp.hits().hits()) {
            double score = hit.score() != null ? hit.score() : 0.0;
            if (score < esMinScore) {
                continue;
            }
            Map<String, Object> src = hit.source();
            if (src == null) {
                continue;
            }
            hits.add(new SemanticIndexDtos.SearchHit(
                    String.valueOf(src.getOrDefault("doc_id", hit.id())),
                    String.valueOf(src.getOrDefault("doc_type", "")),
                    String.valueOf(src.getOrDefault("code", "")),
                    src.get("model_id") instanceof Number n ? n.longValue() : null,
                    String.valueOf(src.getOrDefault("name", "")),
                    score,
                    "ES"));
        }
        return hits;
    }

    private void ensureEsIndex(ElasticsearchClient client) throws Exception {
        synchronized (esIndexLock) {
            boolean exists = client.indices().exists(e -> e.index(SemanticIndexDtos.ES_INDEX)).value();
            if (exists) {
                return;
            }
            try {
                client.indices().create(c -> c
                        .index(SemanticIndexDtos.ES_INDEX)
                        .mappings(m -> m
                                .properties("doc_id", p -> p.keyword(k -> k))
                                .properties("doc_type", p -> p.keyword(k -> k))
                                .properties("code", p -> p.keyword(k -> k))
                                .properties("status", p -> p.keyword(k -> k))
                                .properties("model_id", p -> p.long_(l -> l))
                                .properties("name", p -> p.text(t -> t))
                                .properties("synonyms", p -> p.text(t -> t))
                                .properties("enum_values", p -> p.text(t -> t))
                                .properties("text", p -> p.text(t -> t))
                                .properties("formula_desc", p -> p.text(t -> t))));
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : "";
                if (!msg.contains("resource_already_exists_exception")) {
                    throw ex;
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Milvus Operations (sem_meta_vec)
    // -------------------------------------------------------------------------

    private void upsertMilvus(long tenantId, List<SemanticIndexDtos.SemanticDoc> docs) {
        List<String> texts = docs.stream().map(SemanticLayerStoreService::buildCompositeText).toList();
        AiGatewayClient.EmbeddingResult emb = aiGatewayClient.embed(
                tenantId, SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, texts);
        List<float[]> vectors = emb != null ? emb.getVectors() : List.of();
        if (vectors.size() != docs.size()) {
            throw new IllegalStateException("Embedding 向量数量与文档数不匹配: " + vectors.size() + " vs " + docs.size());
        }
        MilvusClientV2 client = getMilvusClient();
        ensureMilvusCollection(client, vectors.get(0).length);

        List<JsonObject> rows = new ArrayList<>(docs.size());
        for (int i = 0; i < docs.size(); i++) {
            SemanticIndexDtos.SemanticDoc doc = docs.get(i);
            JsonObject row = new JsonObject();
            row.addProperty("doc_id", doc.docId());
            row.addProperty("doc_type", doc.docType());
            row.addProperty("code", doc.code());
            row.addProperty("model_id", doc.modelId() != null ? doc.modelId() : 0L);
            row.addProperty("name", doc.name());
            JsonArray vec = new JsonArray();
            for (float v : vectors.get(i)) {
                vec.add(v);
            }
            row.add("vector", vec);
            rows.add(row);
        }
        client.upsert(UpsertReq.builder()
                .collectionName(SemanticIndexDtos.MILVUS_COLLECTION)
                .data(rows)
                .build());
    }

    private void deleteMilvus(List<String> docIds) {
        try {
            MilvusClientV2 client = getMilvusClient();
            if (!client.hasCollection(HasCollectionReq.builder()
                    .collectionName(SemanticIndexDtos.MILVUS_COLLECTION).build())) {
                return;
            }
            String joined = docIds.stream()
                    .map(id -> "\"" + id + "\"")
                    .reduce((a, b) -> a + "," + b)
                    .orElse("");
            client.delete(DeleteReq.builder()
                    .collectionName(SemanticIndexDtos.MILVUS_COLLECTION)
                    .filter("doc_id in [" + joined + "]")
                    .build());
        } catch (Exception ex) {
            log.error("[SemanticStore] Milvus delete 失败: err={}", ex.getMessage(), ex);
            throw new IllegalStateException("语义层 Milvus 删除失败: " + ex.getMessage(), ex);
        }
    }

    private List<SemanticIndexDtos.SearchHit> searchMilvus(
            long tenantId, String query, List<String> docTypes, int topK) {
        MilvusClientV2 client = getMilvusClient();
        if (!client.hasCollection(HasCollectionReq.builder()
                .collectionName(SemanticIndexDtos.MILVUS_COLLECTION).build())) {
            return List.of();
        }
        AiGatewayClient.EmbeddingResult emb = aiGatewayClient.embed(
                tenantId, SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, List.of(query));
        if (emb == null || emb.getVectors() == null || emb.getVectors().isEmpty()) {
            return List.of();
        }
        var builder = SearchReq.builder()
                .collectionName(SemanticIndexDtos.MILVUS_COLLECTION)
                .data(List.of(new FloatVec(emb.getVectors().get(0))))
                .topK(topK)
                .outputFields(List.of("doc_id", "doc_type", "code", "model_id", "name"));
        if (docTypes != null && !docTypes.isEmpty()) {
            String filterVals = docTypes.stream()
                    .map(t -> "\"" + t.replace("\"", "") + "\"")
                    .reduce((a, b) -> a + "," + b)
                    .orElse("");
            builder.filter("doc_type in [" + filterVals + "]");
        }
        SearchResp resp = client.search(builder.build());
        List<SemanticIndexDtos.SearchHit> hits = new ArrayList<>();
        if (resp.getSearchResults() == null || resp.getSearchResults().isEmpty()) {
            return hits;
        }
        for (SearchResp.SearchResult r : resp.getSearchResults().get(0)) {
            if (r.getScore() < milvusMinScore) {
                continue;
            }
            Map<String, Object> entity = r.getEntity();
            Object modelVal = entity.get("model_id");
            Long modelId = modelVal instanceof Number n && n.longValue() > 0 ? n.longValue() : null;
            hits.add(new SemanticIndexDtos.SearchHit(
                    String.valueOf(entity.getOrDefault("doc_id", "")),
                    String.valueOf(entity.getOrDefault("doc_type", "")),
                    String.valueOf(entity.getOrDefault("code", "")),
                    modelId,
                    String.valueOf(entity.getOrDefault("name", "")),
                    r.getScore(),
                    "MILVUS"));
        }
        return hits;
    }

    private void ensureMilvusCollection(MilvusClientV2 client, int dimension) {
        synchronized (milvusCollectionLock) {
            if (client.hasCollection(HasCollectionReq.builder()
                    .collectionName(SemanticIndexDtos.MILVUS_COLLECTION).build())) {
                return;
            }
            CreateCollectionReq.CollectionSchema schema = client.createSchema();
            schema.addField(AddFieldReq.builder().fieldName("doc_id").dataType(DataType.VarChar).maxLength(128).isPrimaryKey(true).build());
            schema.addField(AddFieldReq.builder().fieldName("doc_type").dataType(DataType.VarChar).maxLength(32).build());
            schema.addField(AddFieldReq.builder().fieldName("code").dataType(DataType.VarChar).maxLength(128).build());
            schema.addField(AddFieldReq.builder().fieldName("model_id").dataType(DataType.Int64).build());
            schema.addField(AddFieldReq.builder().fieldName("name").dataType(DataType.VarChar).maxLength(256).build());
            schema.addField(AddFieldReq.builder().fieldName("vector").dataType(DataType.FloatVector).dimension(dimension).build());

            IndexParam vecIndex = IndexParam.builder()
                    .fieldName("vector")
                    .indexType(IndexParam.IndexType.AUTOINDEX)
                    .metricType(IndexParam.MetricType.COSINE)
                    .build();
            try {
                client.createCollection(CreateCollectionReq.builder()
                        .collectionName(SemanticIndexDtos.MILVUS_COLLECTION)
                        .collectionSchema(schema)
                        .indexParams(List.of(vecIndex))
                        .build());
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : "";
                if (!msg.toLowerCase(Locale.ROOT).contains("already exist")) {
                    throw ex;
                }
            }
        }
    }

    private static void assertBulkSuccess(BulkResponse bulkResp, String action) {
        if (bulkResp != null && bulkResp.errors()) {
            String firstErr = bulkResp.items().stream()
                    .filter(item -> item.error() != null)
                    .map(BulkResponseItem::error)
                    .map(e -> e.type() + ": " + e.reason())
                    .findFirst()
                    .orElse("unknown bulk error");
            throw new IllegalStateException("语义层 ES bulk " + action + " 存在失败子项: " + firstErr);
        }
    }

    private static void validateDocs(List<SemanticIndexDtos.SemanticDoc> docs) {
        for (SemanticIndexDtos.SemanticDoc doc : docs) {
            if (!SAFE_DOC_ID.matcher(doc.docId()).matches()) {
                throw new BusinessException(400, "非法 docId: " + doc.docId());
            }
            String dt = doc.docType().trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_DOC_TYPES.contains(dt)) {
                throw new BusinessException(400, "不支持的 docType: " + doc.docType());
            }
        }
    }

    private static void validateDocIds(List<String> docIds) {
        for (String docId : docIds) {
            if (docId == null || !SAFE_DOC_ID.matcher(docId).matches()) {
                throw new BusinessException(400, "非法 docId: " + docId);
            }
        }
    }

    private static List<String> validateDocTypes(List<String> docTypes) {
        if (docTypes == null || docTypes.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(docTypes.size());
        for (String dt : docTypes) {
            if (dt == null || dt.isBlank()) {
                continue;
            }
            String upper = dt.trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_DOC_TYPES.contains(upper)) {
                throw new BusinessException(400, "不支持的 docType 过滤: " + dt);
            }
            normalized.add(upper);
        }
        return normalized;
    }

    private static String buildCompositeText(SemanticIndexDtos.SemanticDoc doc) {
        StringBuilder sb = new StringBuilder();
        sb.append(doc.name()).append(' ').append(doc.code());
        if (StringUtils.hasText(doc.text())) {
            sb.append(' ').append(doc.text());
        }
        if (doc.synonyms() != null && !doc.synonyms().isEmpty()) {
            sb.append(' ').append(String.join(" ", doc.synonyms()));
        }
        if (doc.enumValues() != null && !doc.enumValues().isEmpty()) {
            sb.append(' ').append(String.join(" ", doc.enumValues()));
        }
        if (StringUtils.hasText(doc.formulaDesc())) {
            sb.append(' ').append(doc.formulaDesc());
        }
        return sb.toString();
    }

    private MilvusClientV2 getMilvusClient() {
        MilvusClientV2 c = milvusClient;
        if (c != null) {
            return c;
        }
        synchronized (this) {
            if (milvusClient == null) {
                ConnectConfig.ConnectConfigBuilder builder = ConnectConfig.builder()
                        .uri(properties.getMilvus().getUri())
                        .connectTimeoutMs(3000L);
                if (StringUtils.hasText(properties.getMilvus().getToken())) {
                    builder.token(properties.getMilvus().getToken());
                }
                milvusClient = new MilvusClientV2(builder.build());
            }
            return milvusClient;
        }
    }

    private ElasticsearchClient getEsClient() {
        ElasticsearchClient c = esClient;
        if (c != null) {
            return c;
        }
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
            return esClient;
        }
    }

    @PreDestroy
    public void destroy() {
        if (milvusClient != null) {
            try {
                milvusClient.close();
            } catch (Exception ignored) {
                // ignore shutdown error
            }
        }
        if (esClient != null) {
            try {
                esClient.close();
            } catch (Exception ignored) {
                // ignore shutdown error
            }
        }
    }
}
