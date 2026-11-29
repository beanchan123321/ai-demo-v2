package com.aidemo.api.aigateway.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 内部精排响应 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RerankResponse {

    private String model;
    private List<RerankItem> results;

    /**
     * 精排结果单项：文档下标与相关性得分。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RerankItem {
        private Integer index;
        private Double score;
    }
}
