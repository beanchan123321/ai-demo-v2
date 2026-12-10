package com.aidemo.api.kb.ingestion.chunk;

import org.springframework.util.StringUtils;

/**
 * 统一语境构建器（B1-4 / Step 4 Rerank 复用）：
 * 仅在调用 Embedding 或 Rerank 时组装增强前缀，绝不污染落盘 kb_chunk.content 原文。
 */
public final class ContextualTextBuilder {

    private ContextualTextBuilder() {}

    public static String build(String docTitle, String scopeKey, String sectionPath, String body) {
        StringBuilder prefix = new StringBuilder();
        if (StringUtils.hasText(scopeKey)) {
            prefix.append("[限定对象: ").append(scopeKey.trim()).append("] ");
        }
        if (StringUtils.hasText(docTitle)) {
            prefix.append("【").append(docTitle.trim()).append("】");
        }
        if (StringUtils.hasText(sectionPath)) {
            if (!prefix.isEmpty() && prefix.charAt(prefix.length() - 1) != ' ') {
                prefix.append(' ');
            }
            prefix.append(sectionPath.trim());
        }
        String safeBody = body != null ? body : "";
        if (prefix.isEmpty()) {
            return safeBody;
        }
        if (safeBody.isEmpty()) {
            return prefix.toString().trim();
        }
        return prefix.toString().trim() + "\n" + safeBody;
    }
}
