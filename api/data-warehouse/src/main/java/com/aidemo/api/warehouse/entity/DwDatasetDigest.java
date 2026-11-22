package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 数据集摘要实体类，对应表 dw_dataset_digest。
 * <p>用于存储数据集的统计摘要信息，包括数据量估算、时间范围、更新频率和数据域等元数据，
 * 为数据治理和数据质量监控提供基础信息。</p>
 *
 * @see DwDatasetTable
 */
@Data
public class DwDatasetDigest {
    /** 主键ID */
    private Long id;
    
    /** 关联的数据集ID，对应 dw_dataset_table.id */
    private Long datasetId;
    
    /** 数据集摘要描述 */
    private String summary;
    
    /** 预估行数 */
    private Long rowCountEstimate;
    
    /** 数据时间范围，如 "2024-01~2024-12" */
    private String timeRange;
    
    /** 数据更新频率，如 "daily"、"hourly"、"realtime" */
    private String updateFrequency;
    
    /** 数据域，如 "finance"、"sales"、"inventory" */
    private String dataDomain;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
