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

    List<String> queryGraphPaths(long tenantId, List<String> entities, int maxHops);

    List<RetrievalDtos.ChunkCandidate> searchBm25(long tenantId,
                                                  Set<String> aclRoles,
                                                  Long kbId,
                                                  List<Long> categoryIds,
                                                  String query,
                                                  int topK);

    List<RetrievalDtos.ChunkCandidate> searchVector(long tenantId,
                                                    Set<String> aclRoles,
                                                    Long kbId,
                                                    List<Long> categoryIds,
                                                    float[] queryVector,
                                                    int topK);
}
