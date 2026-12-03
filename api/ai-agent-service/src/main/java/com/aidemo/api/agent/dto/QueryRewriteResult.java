package com.aidemo.api.agent.dto;

import java.util.List;

/**
 * 前置 Query Rewrite 与轻量意图识别结构化输出。
 */
public record QueryRewriteResult(
        String rewrittenQuery,
        DomainIntent domainIntent,
        double confidence,
        boolean ambiguous,
        List<String> candidateOptions,
        boolean skipOntologyTools
) {
    public QueryRewriteResult(String rewrittenQuery, DomainIntent domainIntent,
                              double confidence, boolean ambiguous, List<String> candidateOptions) {
        this(rewrittenQuery, domainIntent, confidence, ambiguous, candidateOptions, false);
    }

    public enum DomainIntent {
        ADMIN_OPS,
        KB_QA,
        MONITOR_TRIAGE,
        CHITCHAT,
        AMBIGUOUS
    }
}
