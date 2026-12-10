package com.aidemo.api.warehouse.semantic.metadata.dto;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * 语义元数据管理请求/响应 DTO。
 */
public final class SemanticMetadataDtos {

    private SemanticMetadataDtos() {
    }

    public record IdReq(@NotNull(message = "id 不能为空") Long id) {
    }

    public record InitFromDatasetReq(
            @NotNull(message = "datasetId 不能为空") Long datasetId,
            @Pattern(regexp = "^$|^[a-zA-Z_]\\w{0,63}$", message = "code 格式不合法") String modelCode,
            String modelName,
            String ontologyObjectCode,
            String operator
    ) {
    }

    public record InitFromDatasetResp(
            SemModel model,
            List<SemDimension> dimensions
    ) {
    }

    public record ModelQueryReq(String keyword, String approvalStatus) {
    }

    public record DimensionQueryReq(Long modelId, String keyword, String status) {
    }

    public record MetricQueryReq(Long modelId, String keyword, String approvalStatus) {
    }

    public record RelationQueryReq(Long modelId, String status) {
    }

    public record GoldenQaQueryReq(String routeType, String status, String keyword) {
    }

    public record ApprovalReq(
            @NotNull(message = "id 不能为空") Long id,
            @NotBlank(message = "targetStatus 不能为空") String targetStatus,
            String operator
    ) {
    }

    public record RelationStatusReq(
            @NotNull(message = "id 不能为空") Long id,
            @NotBlank(message = "status 不能为空")
            @Pattern(regexp = "^(ACTIVE|DISABLED)$", message = "status 仅支持 ACTIVE/DISABLED")
            String status,
            String operator
    ) {
    }
}
