package com.aidemo.api.kb.retrieval.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 意图漏斗结构化输出。
 */
// S9438 局部抑制：@Data 生成 setter 供 Jackson 反序列化 LLM JSON 输出赋值，字段加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IntentResult {

    public enum L1Intent {
        CHITCHAT, WIKI_LOOKUP, COMPLEX_QA
    }

    public enum QueryShape {
        SINGLE_ENTITY, COMPARISON, ENUMERATION
    }

    private L1Intent l1Intent = L1Intent.COMPLEX_QA;
    private String rewrittenQuery;
    private List<String> entities = List.of();
    private List<Long> categoryIds = List.of();
    private boolean needGraph;
    private boolean needDetail;
    private List<String> subQueries = List.of();
    private boolean needRealtimeData;
    private String routeTarget = "KB";
    private List<String> targetScopeKeys = List.of();
    private QueryShape queryShape = QueryShape.SINGLE_ENTITY;

    public IntentResult(L1Intent l1Intent, String rewrittenQuery, List<String> entities, List<Long> categoryIds,
                        boolean needGraph, boolean needDetail, List<String> subQueries,
                        boolean needRealtimeData, String routeTarget) {
        this(l1Intent, rewrittenQuery, entities, categoryIds, needGraph, needDetail, subQueries,
                needRealtimeData, routeTarget, List.of(), QueryShape.SINGLE_ENTITY);
    }
}
