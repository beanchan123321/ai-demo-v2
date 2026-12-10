package com.aidemo.api.kb.retrieval.dto;

import java.util.List;

/**
 * ENTITY_RECALL_MODE 请求/结果 DTO 与检索模式枚举。
 */
public final class EntityRecallDtos {

    private EntityRecallDtos() {}

    /** 检索模式：QA_MODE=现有 Wiki 优先 + Milvus/ES 兜底；ENTITY_RECALL_MODE=实体主键三路并集召回。 */
    public enum RetrievalMode { QA_MODE, ENTITY_RECALL_MODE }

    /** 实体主键类型：PRIMARY_KEY=已是业务主键；CANDIDATE_NAME=仅候选名需解析；HASH=敏感实体仅存哈希。 */
    public static final String ID_KIND_PRIMARY_KEY = "PRIMARY_KEY";
    public static final String ID_KIND_CANDIDATE_NAME = "CANDIDATE_NAME";

    public record EntityRecallRequest(
            Long kbId,
            String query,
            String entityType,
            Integer topK,
            /** 基于文档 Metadata 的标量预过滤（biz_entity），可空。 */
            String bizEntity,
            /** ALIAS_RESOLVE 实体的 Wiki 词条仅含名称：传 CANDIDATE_NAME，默认 PRIMARY_KEY。 */
            String idKindHint
    ) {}

    public record EntityCitation(String kind, long id, List<Long> chunkIds) {}

    public record EntityRecallResult(
            String entityType,
            String idKind,
            List<String> entityIds,
            int totalBeforeTruncate,
            boolean truncated,
            int topK,
            int wikiCount,
            int bm25Count,
            int vectorCount,
            List<EntityCitation> citations
    ) {
        public static EntityRecallResult empty(String entityType, int topK) {
            return new EntityRecallResult(entityType, ID_KIND_PRIMARY_KEY, List.of(), 0, false, topK, 0, 0, 0, List.of());
        }
    }
}
