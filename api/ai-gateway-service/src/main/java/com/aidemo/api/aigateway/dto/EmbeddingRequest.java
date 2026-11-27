package com.aidemo.api.aigateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 内部向量化请求 DTO。
 */
@Data
public class EmbeddingRequest {

    @NotBlank(message = "logicCode 不能为空")
    private String logicCode;

    @NotEmpty(message = "texts 不能为空")
    private List<String> texts;
}
