package com.aidemo.api.kb.chat.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * 流式知识问答请求 DTO。
 */
public record KbChatRequest(
        Long kbId,
        List<Long> categoryIds,
        @NotBlank(message = "问题不能为空")
        String query
) {}
