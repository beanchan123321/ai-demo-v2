package com.aidemo.api.aigateway.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 内部对话响应 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatCompletionResponse {

    private String model;
    private String content;
    private Integer inputTokens;
    private Integer outputTokens;
}
