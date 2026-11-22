package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 查询推荐实体类，对应表 dw_dataset_recommend。
 * <p>用于存储数据集的智能查询推荐配置，包括推荐过滤器、维度、指标、时间字段和示例查询等，
 * 为AI辅助查询和数据分析提供推荐依据。</p>
 *
 * @see DwDatasetTable
 */
@Data
public class DwDatasetRecommend {
    /** 主键ID */
    private Long id;
    
    /** 关联的数据集ID，对应 dw_dataset_table.id */
    private Long datasetId;
    
    /** 推荐过滤器，JSON数组格式，如 [{"field":"status","value":"active"}] */
    private String recommendedFilters;
    
    /** 推荐维度字段，JSON数组格式，如 ["region","product_category"] */
    private String recommendedDimensions;
    
    /** 推荐指标字段，JSON数组格式，如 ["sales_amount","order_count"] */
    private String recommendedMetrics;
    
    /** 推荐时间字段名，用于时间序列分析 */
    private String recommendedTimeField;
    
    /** 示例查询，JSON数组格式，如 ["查询各区域销售额","统计月度订单趋势"] */
    private String sampleQueries;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
