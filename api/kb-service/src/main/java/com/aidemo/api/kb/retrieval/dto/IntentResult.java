package com.aidemo.api.kb.retrieval.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 意图漏斗结构化输出。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IntentResult {

    public enum L1Intent {
        CHITCHAT, WIKI_LOOKUP, COMPLEX_QA
    }

    private L1Intent l1Intent = L1Intent.COMPLEX_QA;
    private String rewrittenQuery;
    private List<String> entities = List.of();
    private List<Long> categoryIds = List.of();
    private boolean needGraph;
    private boolean needDetail;
}
