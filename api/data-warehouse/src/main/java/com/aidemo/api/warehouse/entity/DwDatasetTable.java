package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据集定义实体类，对应表 dw_dataset_table。
 * <p>数据集的核心定义实体，记录数据集的名称、类型、数据源、分组等基本信息，
 * 是数据仓库模块的核心实体，关联字段、JOIN、摘要等多个子实体。</p>
 *
 * @see DwDatasetField
 * @see DwDatasetJoin
 * @see DwDatasetDigest
 */
@Data
public class DwDatasetTable implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    private Long id;
    
    /** 数据集名称 */
    private String name;
    
    /** 所属分组ID，对应 dw_dataset_group.id */
    private Long groupId;
    
    /** 关联数据源ID，对应 dw_datasource.id */
    private Long datasourceId;
    
    /** 数据集类型: db=数据库表, sql=SQL查询, api=API接口, excel=Excel文件 */
    private String type;
    
    /** 数据集配置信息，JSON格式，存储SQL语句、API地址、文件路径等 */
    private String info;
    
    /** 是否已同步到 Doris: 0=未同步, 1=已同步 */
    private Integer dorisSync;
    
    /** Doris 中对应表名 */
    private String dorisTable;
    
    /** 创建人 */
    private String createBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
    
    /** 删除标记: 0=正常, 1=已删除 */
    private Integer deleted;
}
