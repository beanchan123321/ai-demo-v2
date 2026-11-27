package com.aidemo.api.aigateway.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 内部向量化响应 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmbeddingResponse {

    private String model;
    private List<float[]> vectors;
    private Integer totalTokens;
}
