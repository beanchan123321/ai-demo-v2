package com.aidemo.api.kb.ingestion.store;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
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
import io.milvus.v2.service.vector.request.QueryReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import io.milvus.v2.service.vector.response.QueryResp;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Milvus 向量库写入实现（含权限、版本、实体、权威度与向量版本标量元数据）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MilvusVectorWriter implements VectorStoreWriter {

    private static final String FIELD_VECTOR = "vector";
    private static final String FIELD_CHUNK_ID = "chunk_id";
    private static final String FIELD_DOC_ID = "doc_id";
    private static final String FIELD_KB_ID = "kb_id";
    private static final String FIELD_CATEGORY_ID = "category_id";
    private static final String FIELD_TENANT_ID = "tenant_id";
    private static final String FIELD_ACL_ROLES = "acl_roles";
    private static final String FIELD_WINDOW_CONTENT = "window_content";
    private static final String FIELD_WINDOW_START = "window_start";
    private static final String FIELD_WINDOW_END = "window_end";
    private static final String FIELD_DOC_TITLE = "doc_title";
    private static final String FIELD_TAGS = "tags";
    private static final String FIELD_BIZ_ENTITY = "biz_entity";
    private static final String FIELD_DOC_VERSION = "doc_version";
    private static final String FIELD_EFFECTIVE_DATE = "effective_date";
    private static final String FIELD_DOC_STATUS = "doc_status";
    private static final String FIELD_ORG_SCOPE = "org_scope";
    private static final String FIELD_VISIBLE_ROLES = "visible_roles";
    private static final String FIELD_AUTHORITY_SCORE = "authority_score";
    private static final String FIELD_EMBEDDING_MODEL_VERSION = "embedding_model_version";
    private static final String FIELD_TOPIC_KEY = "topic_key";
    private static final String FIELD_SCOPE_KEY = "scope_key";
    private static final String FIELD_ACL_MODE = "acl_mode";
    private static final String FIELD_ACL_USERS = "acl_users";
    private static final String FIELD_PERM_BUCKET_HASH = "perm_bucket_hash";

    private static final List<String> ALL_FIELDS = List.of(
            FIELD_CHUNK_ID, FIELD_DOC_ID, FIELD_KB_ID, FIELD_CATEGORY_ID, FIELD_TENANT_ID,
            FIELD_ACL_ROLES, FIELD_WINDOW_CONTENT, FIELD_WINDOW_START, FIELD_WINDOW_END,
            FIELD_DOC_TITLE, FIELD_TAGS, FIELD_BIZ_ENTITY, FIELD_DOC_VERSION, FIELD_EFFECTIVE_DATE,
            FIELD_DOC_STATUS, FIELD_ORG_SCOPE, FIELD_VISIBLE_ROLES, FIELD_AUTHORITY_SCORE,
            FIELD_EMBEDDING_MODEL_VERSION, FIELD_TOPIC_KEY, FIELD_SCOPE_KEY, FIELD_ACL_MODE,
            FIELD_ACL_USERS, FIELD_PERM_BUCKET_HASH, FIELD_VECTOR
    );

    private final IngestionProperties properties;
    private volatile MilvusClientV2 client;
    private final ReentrantLock collectionInitLock = new ReentrantLock();
    private final Set<String> initializedCollections = ConcurrentHashMap.newKeySet();

    private static final int MILVUS_MAX_BATCH_ITEMS = 150;
    private static final long MILVUS_MAX_BATCH_BYTES = 6L * 1024 * 1024;
    private static final int ESTIMATED_RECORD_OVERHEAD_BYTES = 512;

    @Override
    public void deleteByDoc(long tenantId, long docId) {
        if (!properties.getMilvus().isEnabled()) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        if (!hasCollection(milvus, collection)) {
            return;
        }
        String filter = "tenant_id == " + tenantId + " && doc_id == " + docId;
        milvus.delete(DeleteReq.builder()
                .collectionName(collection)
                .filter(filter)
                .build());
    }

    @Override
    public void deleteByDocExceptVersion(long tenantId, long docId, int keepDocVersion) {
        if (!properties.getMilvus().isEnabled()) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        if (!hasCollection(milvus, collection)) {
            return;
        }
        String filter = "tenant_id == " + tenantId + " && doc_id == " + docId + " && doc_version != " + keepDocVersion;
        milvus.delete(DeleteReq.builder()
                .collectionName(collection)
                .filter(filter)
                .build());
    }

    @Override
    public void upsertChunks(List<VectorChunkRecord> records) {
        if (!properties.getMilvus().isEnabled() || records == null || records.isEmpty()) {
            return;
        }
        String activeVer = properties.getMilvus().getActiveModelVersion();
        if (properties.getMilvus().isStrictModelVersionGuard() && StringUtils.hasText(activeVer)) {
            for (VectorChunkRecord rec : records) {
                String recVer = StringUtils.hasText(rec.embeddingModelVersion()) ? rec.embeddingModelVersion() : "v1";
                if (!activeVer.equals(recVer)) {
                    throw new IllegalStateException(
                            "禁止不同 Embedding 模型版本混写同一 Milvus 集合: active=" + activeVer + ", incoming=" + recVer);
                }
            }
        }
        upsertChunksToCollection(properties.getMilvus().getCollection(), records);
    }

    @Override
    public void upsertChunksToCollection(String collection, List<VectorChunkRecord> records) {
        if (!properties.getMilvus().isEnabled() || records == null || records.isEmpty() || !StringUtils.hasText(collection)) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        int dim = records.getFirst().vector() != null && records.getFirst().vector().length > 0
                ? records.getFirst().vector().length
                : properties.getMilvus().getDimension();
        ensureCollection(milvus, collection, dim);

        List<List<VectorChunkRecord>> batches = partitionBatches(records, MILVUS_MAX_BATCH_ITEMS, MILVUS_MAX_BATCH_BYTES);
        for (List<VectorChunkRecord> batch : batches) {
            List<JsonObject> rows = new ArrayList<>(batch.size());
            for (VectorChunkRecord rec : batch) {
                rows.add(toJsonRow(rec));
            }
            milvus.upsert(UpsertReq.builder()
                    .collectionName(collection)
                    .data(rows)
                    .build());
        }
    }

    public static List<List<VectorChunkRecord>> partitionBatches(List<VectorChunkRecord> records, int maxItems, long maxBytes) {
        List<List<VectorChunkRecord>> batches = new ArrayList<>();
        if (records == null || records.isEmpty()) {
            return batches;
        }
        List<VectorChunkRecord> current = new ArrayList<>();
        long currentBytes = 0L;
        for (VectorChunkRecord rec : records) {
            long est = estimateRecordBytes(rec);
            if (!current.isEmpty() && (current.size() >= maxItems || currentBytes + est >= maxBytes)) {
                batches.add(current);
                current = new ArrayList<>();
                currentBytes = 0L;
            }
            current.add(rec);
            currentBytes += est;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    private static long estimateRecordBytes(VectorChunkRecord rec) {
        long size = ESTIMATED_RECORD_OVERHEAD_BYTES;
        if (rec.vector() != null) {
            size += rec.vector().length * 12L;
        }
        if (rec.windowContent() != null) {
            size += rec.windowContent().length() * 3L;
        }
        if (rec.docTitle() != null) {
            size += rec.docTitle().length() * 3L;
        }
        return size;
    }

    @Override
    public long countCollectionEntities(String collection) {
        if (!properties.getMilvus().isEnabled() || !StringUtils.hasText(collection)) {
            return 0L;
        }
        MilvusClientV2 milvus = getClient();
        if (!hasCollection(milvus, collection)) {
            return 0L;
        }
        try {
            QueryResp resp = milvus.query(QueryReq.builder()
                    .collectionName(collection)
                    .filter("chunk_id > 0")
                    .outputFields(List.of(FIELD_CHUNK_ID))
                    .limit(10000)
                    .build());
            return resp != null && resp.getQueryResults() != null ? resp.getQueryResults().size() : 0L;
        } catch (Exception ex) {
            log.warn("统计 Milvus 集合实体数失败: collection={}, err={}", collection, ex.getMessage());
            return 0L;
        }
    }

    @Override
    public void updateDocStatus(long tenantId, long docId, String docStatus) {
        if (!properties.getMilvus().isEnabled() || !StringUtils.hasText(docStatus)) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        if (!hasCollection(milvus, collection)) {
            return;
        }
        try {
            QueryResp resp = milvus.query(QueryReq.builder()
                    .collectionName(collection)
                    .filter("tenant_id == " + tenantId + " && doc_id == " + docId)
                    .outputFields(ALL_FIELDS)
                    .limit(1000)
                    .build());
            if (resp == null || resp.getQueryResults() == null || resp.getQueryResults().isEmpty()) {
                return;
            }
            List<JsonObject> updatedRows = new ArrayList<>(resp.getQueryResults().size());
            for (QueryResp.QueryResult qr : resp.getQueryResults()) {
                JsonObject row = mapEntityToJson(qr.getEntity(), docStatus);
                if (row != null) {
                    updatedRows.add(row);
                }
            }
            if (!updatedRows.isEmpty()) {
                milvus.upsert(UpsertReq.builder()
                        .collectionName(collection)
                        .data(updatedRows)
                        .build());
            }
        } catch (Exception ex) {
            log.warn("Milvus 更新 doc_status 失败，降级删除旧版向量以防串台: tenantId={}, docId={}, err={}",
                    tenantId, docId, ex.getMessage());
            deleteByDoc(tenantId, docId);
        }
    }

    @Override
    public void updateDocAcl(long tenantId, long docId, String aclMode, String aclRoles,
                             String visibleRoles, String orgScope, String aclUsers, String permBucketHash) {
        if (!properties.getMilvus().isEnabled()) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        if (!hasCollection(milvus, collection)) {
            return;
        }
        try {
            QueryResp resp = milvus.query(QueryReq.builder()
                    .collectionName(collection)
                    .filter("tenant_id == " + tenantId + " && doc_id == " + docId)
                    .outputFields(ALL_FIELDS)
                    .limit(2000)
                    .build());
            if (resp == null || resp.getQueryResults() == null || resp.getQueryResults().isEmpty()) {
                return;
            }
            List<JsonObject> updatedRows = new ArrayList<>(resp.getQueryResults().size());
            for (QueryResp.QueryResult qr : resp.getQueryResults()) {
                JsonObject row = mapEntityToJson(qr.getEntity(), safeStr(qr.getEntity().get(FIELD_DOC_STATUS)));
                if (row != null) {
                    row.addProperty(FIELD_ACL_MODE, truncate(
                            StringUtils.hasText(aclMode) ? aclMode : "SPACE_INHERIT", 32));
                    row.addProperty(FIELD_ACL_ROLES, truncate(safeStr(aclRoles), 1024));
                    row.addProperty(FIELD_VISIBLE_ROLES, truncate(safeStr(visibleRoles), 512));
                    row.addProperty(FIELD_ORG_SCOPE, truncate(safeStr(orgScope), 512));
                    row.addProperty(FIELD_ACL_USERS, truncate(safeStr(aclUsers), 512));
                    row.addProperty(FIELD_PERM_BUCKET_HASH, truncate(safeStr(permBucketHash), 64));
                    updatedRows.add(row);
                }
            }
            if (!updatedRows.isEmpty()) {
                milvus.upsert(UpsertReq.builder()
                        .collectionName(collection)
                        .data(updatedRows)
                        .build());
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Milvus 原地更新文档 ACL 失败: tenantId=" + tenantId + ", docId=" + docId, ex);
        }
    }

    @Override
    public Set<Long> listIndexedDocIds(long tenantId, int limit) {
        return listIndexedDocIdsPage(tenantId, 0L, Math.max(1, Math.min(limit, 5000))).docIds();
    }

    @Override
    public DocIdPage listIndexedDocIdsPage(long tenantId, long afterChunkId, int pageSize) {
        if (!properties.getMilvus().isEnabled()) {
            return new DocIdPage(Set.of(), afterChunkId, false);
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        if (!hasCollection(milvus, collection)) {
            return new DocIdPage(Set.of(), afterChunkId, false);
        }
        int safeSize = Math.max(1, Math.min(pageSize, 5000));
        try {
            QueryResp resp = milvus.query(QueryReq.builder()
                    .collectionName(collection)
                    .filter("tenant_id == " + tenantId + " && chunk_id > " + afterChunkId)
                    .outputFields(List.of(FIELD_CHUNK_ID, FIELD_DOC_ID))
                    .limit(safeSize)
                    .build());
            Set<Long> docIds = new LinkedHashSet<>();
            long maxChunkId = afterChunkId;
            int rowCount = 0;
            if (resp != null && resp.getQueryResults() != null) {
                rowCount = resp.getQueryResults().size();
                for (QueryResp.QueryResult qr : resp.getQueryResults()) {
                    long chunkId = asLong(qr.getEntity().get(FIELD_CHUNK_ID));
                    if (chunkId > maxChunkId) {
                        maxChunkId = chunkId;
                    }
                    Object val = qr.getEntity().get(FIELD_DOC_ID);
                    if (val instanceof Number n) {
                        docIds.add(n.longValue());
                    } else if (val != null) {
                        docIds.add(Long.parseLong(String.valueOf(val)));
                    }
                }
            }
            boolean hasMore = rowCount >= safeSize && maxChunkId > afterChunkId;
            return new DocIdPage(docIds, maxChunkId, hasMore);
        } catch (Exception ex) {
            log.warn("Milvus 游标列举 doc_id 失败: tenantId={}, afterChunkId={}, err={}", tenantId, afterChunkId, ex.getMessage());
            return new DocIdPage(Set.of(), afterChunkId, false);
        }
    }

    private JsonObject toJsonRow(VectorChunkRecord rec) {
        JsonObject row = new JsonObject();
        row.addProperty(FIELD_CHUNK_ID, rec.chunkId());
        row.addProperty(FIELD_DOC_ID, rec.docId());
        row.addProperty(FIELD_KB_ID, rec.kbId());
        row.addProperty(FIELD_CATEGORY_ID, rec.categoryId());
        row.addProperty(FIELD_TENANT_ID, rec.tenantId());
        row.addProperty(FIELD_ACL_ROLES, safeStr(rec.aclRoles()));
        row.addProperty(FIELD_WINDOW_CONTENT, truncate(rec.windowContent(), 65000));
        row.addProperty(FIELD_WINDOW_START, rec.windowStart());
        row.addProperty(FIELD_WINDOW_END, rec.windowEnd());
        row.addProperty(FIELD_DOC_TITLE, truncate(safeStr(rec.docTitle()), 500));
        row.addProperty(FIELD_TAGS, truncate(safeStr(rec.tags()), 500));
        row.addProperty(FIELD_BIZ_ENTITY, truncate(safeStr(rec.bizEntity()), 128));
        row.addProperty(FIELD_DOC_VERSION, rec.docVersion() > 0 ? rec.docVersion() : 1);
        row.addProperty(FIELD_EFFECTIVE_DATE, truncate(safeStr(rec.effectiveDate()), 64));
        row.addProperty(FIELD_DOC_STATUS, StringUtils.hasText(rec.docStatus()) ? rec.docStatus() : "ACTIVE");
        row.addProperty(FIELD_ORG_SCOPE, truncate(safeStr(rec.orgScope()), 500));
        row.addProperty(FIELD_VISIBLE_ROLES, truncate(safeStr(rec.visibleRoles()), 500));
        row.addProperty(FIELD_AUTHORITY_SCORE, rec.authorityScore() > 0 ? rec.authorityScore() : 1.0);
        row.addProperty(FIELD_EMBEDDING_MODEL_VERSION,
                StringUtils.hasText(rec.embeddingModelVersion()) ? rec.embeddingModelVersion() : "v1");
        row.addProperty(FIELD_TOPIC_KEY, truncate(safeStr(rec.topicKey()), 128));
        row.addProperty(FIELD_SCOPE_KEY, truncate(safeStr(rec.scopeKey()), 128));
        row.addProperty(FIELD_ACL_MODE, truncate(
                StringUtils.hasText(rec.aclMode()) ? rec.aclMode() : "SPACE_INHERIT", 32));
        row.addProperty(FIELD_ACL_USERS, truncate(safeStr(rec.aclUsers()), 512));
        row.addProperty(FIELD_PERM_BUCKET_HASH, truncate(safeStr(rec.permBucketHash()), 64));

        JsonArray vec = new JsonArray();
        if (rec.vector() != null) {
            for (float v : rec.vector()) {
                vec.add(v);
            }
        }
        row.add(FIELD_VECTOR, vec);
        return row;
    }

    @SuppressWarnings("unchecked")
    private JsonObject mapEntityToJson(Map<String, Object> entity, String newDocStatus) {
        if (entity == null || !entity.containsKey(FIELD_VECTOR)) {
            return null;
        }
        Object vecObj = entity.get(FIELD_VECTOR);
        if (!(vecObj instanceof List<?> vecList) || vecList.isEmpty()) {
            return null;
        }
        JsonObject row = new JsonObject();
        row.addProperty(FIELD_CHUNK_ID, asLong(entity.get(FIELD_CHUNK_ID)));
        row.addProperty(FIELD_DOC_ID, asLong(entity.get(FIELD_DOC_ID)));
        row.addProperty(FIELD_KB_ID, asLong(entity.get(FIELD_KB_ID)));
        row.addProperty(FIELD_CATEGORY_ID, asLong(entity.get(FIELD_CATEGORY_ID)));
        row.addProperty(FIELD_TENANT_ID, asLong(entity.get(FIELD_TENANT_ID)));
        row.addProperty(FIELD_ACL_ROLES, safeStr(entity.get(FIELD_ACL_ROLES)));
        row.addProperty(FIELD_WINDOW_CONTENT, truncate(safeStr(entity.get(FIELD_WINDOW_CONTENT)), 65000));
        row.addProperty(FIELD_WINDOW_START, asInt(entity.get(FIELD_WINDOW_START)));
        row.addProperty(FIELD_WINDOW_END, asInt(entity.get(FIELD_WINDOW_END)));
        row.addProperty(FIELD_DOC_TITLE, safeStr(entity.get(FIELD_DOC_TITLE)));
        row.addProperty(FIELD_TAGS, safeStr(entity.get(FIELD_TAGS)));
        row.addProperty(FIELD_BIZ_ENTITY, safeStr(entity.get(FIELD_BIZ_ENTITY)));
        row.addProperty(FIELD_DOC_VERSION, Math.max(1, asInt(entity.get(FIELD_DOC_VERSION))));
        row.addProperty(FIELD_EFFECTIVE_DATE, safeStr(entity.get(FIELD_EFFECTIVE_DATE)));
        row.addProperty(FIELD_DOC_STATUS, newDocStatus);
        row.addProperty(FIELD_ORG_SCOPE, safeStr(entity.get(FIELD_ORG_SCOPE)));
        row.addProperty(FIELD_VISIBLE_ROLES, safeStr(entity.get(FIELD_VISIBLE_ROLES)));
        Object authObj = entity.get(FIELD_AUTHORITY_SCORE);
        row.addProperty(FIELD_AUTHORITY_SCORE, authObj instanceof Number n ? n.doubleValue() : 1.0);
        row.addProperty(FIELD_EMBEDDING_MODEL_VERSION,
                StringUtils.hasText(safeStr(entity.get(FIELD_EMBEDDING_MODEL_VERSION)))
                        ? safeStr(entity.get(FIELD_EMBEDDING_MODEL_VERSION)) : "v1");
        row.addProperty(FIELD_TOPIC_KEY, safeStr(entity.get(FIELD_TOPIC_KEY)));
        row.addProperty(FIELD_SCOPE_KEY, safeStr(entity.get(FIELD_SCOPE_KEY)));
        row.addProperty(FIELD_ACL_MODE,
                StringUtils.hasText(safeStr(entity.get(FIELD_ACL_MODE)))
                        ? safeStr(entity.get(FIELD_ACL_MODE)) : "SPACE_INHERIT");
        row.addProperty(FIELD_ACL_USERS, safeStr(entity.get(FIELD_ACL_USERS)));
        row.addProperty(FIELD_PERM_BUCKET_HASH, safeStr(entity.get(FIELD_PERM_BUCKET_HASH)));

        JsonArray vec = new JsonArray();
        for (Object v : (List<Object>) vecList) {
            if (v instanceof Number n) {
                vec.add(n.floatValue());
            }
        }
        row.add(FIELD_VECTOR, vec);
        return row;
    }

    private boolean hasCollection(MilvusClientV2 milvus, String collection) {
        return Boolean.TRUE.equals(milvus.hasCollection(HasCollectionReq.builder()
                .collectionName(collection)
                .build()));
    }

    private void ensureCollection(MilvusClientV2 milvus, String collection, int dim) {
        if (initializedCollections.contains(collection)) {
            return;
        }
        collectionInitLock.lock();
        try {
            if (initializedCollections.contains(collection) || hasCollection(milvus, collection)) {
                initializedCollections.add(collection);
                return;
            }
        CreateCollectionReq.CollectionSchema schema = milvus.createSchema();
        schema.addField(AddFieldReq.builder().fieldName(FIELD_CHUNK_ID).dataType(DataType.Int64).isPrimaryKey(true).autoID(false).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_DOC_ID).dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_KB_ID).dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_CATEGORY_ID).dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_TENANT_ID).dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_ACL_ROLES).dataType(DataType.VarChar).maxLength(1024).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_WINDOW_CONTENT).dataType(DataType.VarChar).maxLength(65535).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_WINDOW_START).dataType(DataType.Int32).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_WINDOW_END).dataType(DataType.Int32).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_DOC_TITLE).dataType(DataType.VarChar).maxLength(512).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_TAGS).dataType(DataType.VarChar).maxLength(512).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_BIZ_ENTITY).dataType(DataType.VarChar).maxLength(128).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_DOC_VERSION).dataType(DataType.Int32).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_EFFECTIVE_DATE).dataType(DataType.VarChar).maxLength(64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_DOC_STATUS).dataType(DataType.VarChar).maxLength(16).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_ORG_SCOPE).dataType(DataType.VarChar).maxLength(512).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_VISIBLE_ROLES).dataType(DataType.VarChar).maxLength(512).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_AUTHORITY_SCORE).dataType(DataType.Float).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_EMBEDDING_MODEL_VERSION).dataType(DataType.VarChar).maxLength(64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_TOPIC_KEY).dataType(DataType.VarChar).maxLength(128).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_SCOPE_KEY).dataType(DataType.VarChar).maxLength(128).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_ACL_MODE).dataType(DataType.VarChar).maxLength(32).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_ACL_USERS).dataType(DataType.VarChar).maxLength(512).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_PERM_BUCKET_HASH).dataType(DataType.VarChar).maxLength(64).build());
        schema.addField(AddFieldReq.builder().fieldName(FIELD_VECTOR).dataType(DataType.FloatVector).dimension(dim).build());

        IndexParam vecIndex = IndexParam.builder()
                .fieldName(FIELD_VECTOR)
                .indexType(IndexParam.IndexType.AUTOINDEX)
                .metricType(IndexParam.MetricType.COSINE)
                .build();

        milvus.createCollection(CreateCollectionReq.builder()
                .collectionName(collection)
                .collectionSchema(schema)
                .indexParams(List.of(vecIndex))
                .build());
        initializedCollections.add(collection);
        log.info("已自动创建 Milvus Collection: {}, dim={}", collection, dim);
        } finally {
            collectionInitLock.unlock();
        }
    }

    private MilvusClientV2 getClient() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    ConnectConfig.ConnectConfigBuilder builder = ConnectConfig.builder()
                            .uri(properties.getMilvus().getUri());
                    if (StringUtils.hasText(properties.getMilvus().getToken())) {
                        builder.token(properties.getMilvus().getToken());
                    }
                    client = new MilvusClientV2(builder.build());
                }
            }
        }
        return client;
    }

    private static String safeStr(Object obj) {
        return obj != null ? String.valueOf(obj) : "";
    }

    private static long asLong(Object val) {
        if (val instanceof Number n) return n.longValue();
        return val != null ? Long.parseLong(String.valueOf(val)) : 0L;
    }

    private static int asInt(Object val) {
        if (val instanceof Number n) return n.intValue();
        return val != null ? Integer.parseInt(String.valueOf(val)) : 0;
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    @PreDestroy
    public void close() {
        if (client != null) {
            client.close();
        }
    }
}
