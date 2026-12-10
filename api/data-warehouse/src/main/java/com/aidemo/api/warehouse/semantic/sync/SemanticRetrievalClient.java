package com.aidemo.api.warehouse.semantic.sync;

import java.util.List;

/**
 * 语义层检索客户端接口（隔离 {@code kb-service} 混合检索调用与本地降级兜底）。
 */
public interface SemanticRetrievalClient {

    record SemanticDocPayload(
            String docId,
            String docType,
            String code,
            Long modelId,
            String name,
            String text,
            List<String> synonyms,
            List<String> enumValues,
            String formulaDesc,
            String status
    ) {
    }

    record SemanticHit(
            String docId,
            String docType,
            String code,
            Long modelId,
            String name,
            double score,
            String source
    ) {
    }

    /**
     * 批量推送语义元数据文档至混合索引；失败时记录补偿队列而不抛异常阻断主流程。
     */
    boolean upsertDocs(List<SemanticDocPayload> docs);

    /**
     * 批量删除语义元数据文档；失败时记录补偿队列而不抛异常阻断主流程。
     */
    boolean deleteDocs(List<String> docIds);

    /**
     * 语义元数据混合检索；{@code kb-service} 不可用时自动降级至 Redis/DB 关键词与同义词匹配。
     */
    List<SemanticHit> search(String query, List<String> docTypes, int topK);
}
