package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/**
 * 实体主键参数化查询（Ontology 主键桥接）DTO。
 */
public final class EntityQueryDtos {

    private EntityQueryDtos() {}

    /**
     * @param datasetOrTable ds:&lt;datasetId&gt;
     * @param pkField        物理主键列（来自 Ontology DataBinding.primaryKeyField）
     * @param entityIds      待查主键值（任意数量，服务端自动分批）
     * @param fields         返回列（可空=全部数据集字段）
     * @param rowScope       行级范围（可空）：field + values + includeNull，由调用方按用户部门计算
     * @param topN           summary 的 TopN 行数（默认 5，最大 50）
     */
    public record EntityQueryReq(
            @NotBlank(message = "datasetOrTable 不能为空") String datasetOrTable,
            @NotBlank(message = "pkField 不能为空") String pkField,
            @NotEmpty(message = "entityIds 不能为空") @Size(max = 20000, message = "单次最多 20000 个主键") List<String> entityIds,
            List<String> fields,
            RowScope rowScope,
            Integer topN
    ) {}

    public record RowScope(String field, List<String> values, boolean includeNull) {}

    /**
     * @param rows           全部明细（完整透传）
     * @param totalRows      命中总行数
     * @param requestedIds   去重后的请求主键数
     * @param matchedIds     数仓命中的不同主键数
     * @param missingIds     未命中数（请求 - 命中）
     * @param batches        实际分批数
     * @param topRows        TopN 行（写入 summary 用）
     * @param parameterized  是否走真 `?` 占位符通道（否则走现有转义 IN 通道）
     */
    public record EntityQueryResult(
            List<Map<String, Object>> rows,
            int totalRows,
            int requestedIds,
            int matchedIds,
            int missingIds,
            int batches,
            List<Map<String, Object>> topRows,
            boolean parameterized,
            String dataSyncedAt
    ) {
        public EntityQueryResult(
                List<Map<String, Object>> rows,
                int totalRows,
                int requestedIds,
                int matchedIds,
                int missingIds,
                int batches,
                List<Map<String, Object>> topRows,
                boolean parameterized) {
            this(rows, totalRows, requestedIds, matchedIds, missingIds, batches, topRows, parameterized,
                    java.time.Instant.now().toString());
        }
    }
}
