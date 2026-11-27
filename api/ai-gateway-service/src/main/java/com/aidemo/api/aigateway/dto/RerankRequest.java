package com.aidemo.api.aigateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 内部精排请求 DTO。
 */
@Data
public class RerankRequest {

    @NotBlank(message = "logicCode 不能为空")
    private String logicCode;

    @NotBlank(message = "query 不能为空")
    private String query;

    @NotEmpty(message = "documents 不能为空")
    private List<String> documents;

    private Integer topN;
}
