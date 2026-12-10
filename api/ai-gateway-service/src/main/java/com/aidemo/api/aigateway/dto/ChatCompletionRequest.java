package com.aidemo.api.aigateway.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 内部对话/结构化抽取请求 DTO。
 */
@Data
public class ChatCompletionRequest {

    @NotBlank(message = "logicCode 不能为空")
    private String logicCode;

    private String systemPrompt;

    @NotBlank(message = "userPrompt 不能为空")
    private String userPrompt;

    private Double temperature;

    /**
     * 可选 JSON Schema；传入时强制模型按该 Schema 输出结构化 JSON。
     */
    private String jsonSchema;

    /**
     * 可选多模态图片列表（支持 data:image/...;base64,... 或图片 URL）。
     */
    private List<String> imageUrls;
}
