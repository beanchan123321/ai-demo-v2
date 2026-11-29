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
import io.milvus.v2.service.vector.request.UpsertReq;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Milvus 向量库写入实现（包含 chunk_id/doc_id/kb_id/category_id/tenant_id/acl_roles/window_content）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MilvusVectorWriter implements VectorStoreWriter {

    // Sonar S1192：重复字段名提取常量
    private static final String FIELD_VECTOR = "vector";

    private final IngestionProperties properties;
    private volatile MilvusClientV2 client;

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
    public void upsertChunks(List<VectorChunkRecord> records) {
        if (!properties.getMilvus().isEnabled() || records == null || records.isEmpty()) {
            return;
        }
        MilvusClientV2 milvus = getClient();
        String collection = properties.getMilvus().getCollection();
        int dim = records.getFirst().vector() != null && records.getFirst().vector().length > 0
                ? records.getFirst().vector().length
                : properties.getMilvus().getDimension();
        ensureCollection(milvus, collection, dim);

        List<JsonObject> rows = new ArrayList<>(records.size());
        for (VectorChunkRecord rec : records) {
            JsonObject row = new JsonObject();
            row.addProperty("chunk_id", rec.chunkId());
            row.addProperty("doc_id", rec.docId());
            row.addProperty("kb_id", rec.kbId());
            row.addProperty("category_id", rec.categoryId());
            row.addProperty("tenant_id", rec.tenantId());
            row.addProperty("acl_roles", rec.aclRoles() != null ? rec.aclRoles() : "");
            row.addProperty("window_content", truncate(rec.windowContent(), 65000));
            row.addProperty("window_start", rec.windowStart());
            row.addProperty("window_end", rec.windowEnd());
            JsonArray vec = new JsonArray();
            if (rec.vector() != null) {
                for (float v : rec.vector()) {
                    vec.add(v);
                }
            }
            row.add(FIELD_VECTOR, vec);
            rows.add(row);
        }
        milvus.upsert(UpsertReq.builder()
                .collectionName(collection)
                .data(rows)
                .build());
    }

    private boolean hasCollection(MilvusClientV2 milvus, String collection) {
        return Boolean.TRUE.equals(milvus.hasCollection(HasCollectionReq.builder()
                .collectionName(collection)
                .build()));
    }

    private synchronized void ensureCollection(MilvusClientV2 milvus, String collection, int dim) {
        if (hasCollection(milvus, collection)) {
            return;
        }
        CreateCollectionReq.CollectionSchema schema = milvus.createSchema();
        schema.addField(AddFieldReq.builder().fieldName("chunk_id").dataType(DataType.Int64).isPrimaryKey(true).autoID(false).build());
        schema.addField(AddFieldReq.builder().fieldName("doc_id").dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName("kb_id").dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName("category_id").dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName("tenant_id").dataType(DataType.Int64).build());
        schema.addField(AddFieldReq.builder().fieldName("acl_roles").dataType(DataType.VarChar).maxLength(1024).build());
        schema.addField(AddFieldReq.builder().fieldName("window_content").dataType(DataType.VarChar).maxLength(65535).build());
        schema.addField(AddFieldReq.builder().fieldName("window_start").dataType(DataType.Int32).build());
        schema.addField(AddFieldReq.builder().fieldName("window_end").dataType(DataType.Int32).build());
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
        log.info("已自动创建 Milvus Collection: {}, dim={}", collection, dim);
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
