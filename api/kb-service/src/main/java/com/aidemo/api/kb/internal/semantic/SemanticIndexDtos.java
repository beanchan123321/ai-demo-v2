package com.aidemo.api.kb.internal.semantic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 语义层混合索引/检索内部接口 DTO（隔离于 {@code bizScene=SEMANTIC_LAYER}）。
 */
public final class SemanticIndexDtos {

    public static final String BIZ_SCENE_SEMANTIC_LAYER = "SEMANTIC_LAYER";
    public static final String MILVUS_COLLECTION = "sem_meta_vec";
    public static final String ES_INDEX = "sem_meta_idx";

    private SemanticIndexDtos() {
    }

    public record SemanticDoc(
            @NotBlank(message = "docId 不能为空") String docId,
            @NotBlank(message = "docType 不能为空") String docType,
            @NotBlank(message = "code 不能为空") String code,
            Long modelId,
            @NotBlank(message = "name 不能为空") String name,
            String text,
            List<String> synonyms,
            List<String> enumValues,
            String formulaDesc,
            String status
    ) {
    }

    public record UpsertReq(
            @NotBlank(message = "bizScene 不能为空") String bizScene,
            @NotEmpty(message = "docs 不能为空")
            @Size(max = 500, message = "单批 docs 不能超过 500 条")
            @Valid
            List<SemanticDoc> docs
    ) {
    }

    public record DeleteReq(
            @NotBlank(message = "bizScene 不能为空") String bizScene,
            @NotEmpty(message = "docIds 不能为空")
            @Size(max = 500, message = "单批 docIds 不能超过 500 条")
            List<String> docIds
    ) {
    }

    public record SearchReq(
            @NotBlank(message = "bizScene 不能为空") String bizScene,
            @NotBlank(message = "query 不能为空") String query,
            List<String> docTypes,
            @Min(1) @Max(50) Integer topK
    ) {
    }

    public record SearchHit(
            String docId,
            String docType,
            String code,
            Long modelId,
            String name,
            double score,
            String source
    ) {
    }

    public record SearchResp(
            String bizScene,
            String collectionName,
            String indexName,
            List<SearchHit> hits,
            boolean degraded
    ) {
    }
}
