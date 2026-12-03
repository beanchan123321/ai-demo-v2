package com.aidemo.api.kb.retrieval.store;

import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;

import java.util.List;
import java.util.Set;

/**
 * Phase 2 多库检索契约（所有方法严格带 tenantId 与 aclRoles 前置过滤）。
 */
public interface RetrievalStoreClient {

    List<RetrievalDtos.WikiHit> searchWiki(long tenantId,
                                           Set<String> aclRoles,
                                           Long kbId,
                                           List<Long> categoryIds,
                                           String query,
                                           int topK);

    default List<RetrievalDtos.WikiHit> searchWiki(long tenantId,
                                                   Set<String> aclRoles,
                                                   Long kbId,
                                                   List<Long> kbIds,
                                                   List<Long> categoryIds,
                                                   String query,
                                                   int topK) {
        return searchWiki(tenantId, aclRoles, kbId, categoryIds, query, topK);
    }

    List<String> queryGraphPaths(long tenantId, List<String> entities, int maxHops);

    List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                  Set<String> aclRoles,
                                                  Long kbId,
                                                  List<Long> categoryIds,
                                                  String query,
                                                  int topK);

    default List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                          Set<String> aclRoles,
                                                          Long kbId,
                                                          List<Long> kbIds,
                                                          List<Long> categoryIds,
                                                          List<Long> docIds,
                                                          String query,
                                                          int topK) {
        return searchBm25(tenantId, aclRoles, kbId, categoryIds, query, topK);
    }

    default List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                          Set<String> aclRoles,
                                                          Long kbId,
                                                          List<Long> kbIds,
                                                          List<Long> categoryIds,
                                                          List<Long> docIds,
                                                          RetrievalDtos.PreFilter preFilter,
                                                          String query,
                                                          int topK) {
        return searchBm25(tenantId, aclRoles, kbId, kbIds, categoryIds, docIds, query, topK);
    }

    List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                    Set<String> aclRoles,
                                                    Long kbId,
                                                    List<Long> categoryIds,
                                                    float[] queryVector,
                                                    int topK);

    default List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                            Set<String> aclRoles,
                                                            Long kbId,
                                                            List<Long> kbIds,
                                                            List<Long> categoryIds,
                                                            List<Long> docIds,
                                                            float[] queryVector,
                                                            int topK) {
        return searchVector(tenantId, aclRoles, kbId, categoryIds, queryVector, topK);
    }

    default List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                            Set<String> aclRoles,
                                                            Long kbId,
                                                            List<Long> kbIds,
                                                            List<Long> categoryIds,
                                                            List<Long> docIds,
                                                            RetrievalDtos.PreFilter preFilter,
                                                            float[] queryVector,
                                                            int topK) {
        return searchVector(tenantId, aclRoles, kbId, kbIds, categoryIds, docIds, queryVector, topK);
    }
}
