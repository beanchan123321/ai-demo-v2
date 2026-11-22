package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 物化表配置实体类，对应表 dw_materialized_table。
 * <p>用于管理物化表的配置信息，包括刷新SQL、刷新间隔、启用状态等，
 * 支持数据库可配置方式替代硬编码SQL，提升查询性能和灵活性。</p>
 *
 * @see DwDatasetTable
 */
@Data
public class DwMaterializedTable {
    /** 主键ID */
    private Long id;
    
    /** 物化表名称 */
    private String tableName;
    
    /** 物化表描述 */
    private String description;
    
    /** 刷新SQL语句，用于重新生成物化表数据 */
    private String refreshSql;
    
    /** 排序序号，用于多表刷新时的执行顺序 */
    private Integer sortOrder;
    
    /** 是否启用: 1=启用, 0=禁用 */
    private Integer enabled;
    
    /** 刷新间隔（秒），默认300秒 */
    private Integer refreshInterval;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
