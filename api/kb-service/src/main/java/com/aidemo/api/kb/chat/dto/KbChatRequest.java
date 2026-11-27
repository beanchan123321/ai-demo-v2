package com.aidemo.api.kb.chat.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * 知识库流式问答请求（支持多轮会话 sessionId）。
 */
public record KbChatRequest(
        Long kbId,
        List<Long> categoryIds,
        @NotBlank(message = "问题不能为空") String query,
        Long sessionId
) {
    public KbChatRequest(Long kbId, List<Long> categoryIds, String query) {
        this(kbId, categoryIds, query, null);
    }
}
