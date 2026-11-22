package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.io.Serializable;

/**
 * 数据集字段实体类，对应表 dw_dataset_field。
 * <p>用于定义数据集中的字段信息，包括原始字段名、显示名、分组类型和数据类型等，
 * 是数据集元数据管理的核心实体。</p>
 *
 * @see DwDatasetTable
 */
@Data
public class DwDatasetField implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    private Long id;
    
    /** 关联的数据集ID，对应 dw_dataset_table.id */
    private Long tableId;
    
    /** 原始字段名（数据库中的列名） */
    private String originName;
    
    /** 字段显示名（用于前端展示） */
    private String name;
    
    /** 分组类型: d=维度, q=度量 */
    private String groupType;
    
    /** 数据库原始类型，如 varchar、int、datetime */
    private String type;
    
    /** 字段注释 */
    private String comment;
    
    /** DE类型: 0=文本, 1=时间, 2=整数, 3=浮点 */
    private Integer deType;
    
    /** 是否选中: 0=未选中, 1=已选中 */
    private Integer checked;
    
    /** 列索引序号 */
    private Integer columnIndex;

    /** 是否计算字段: 0=物理字段, 1=计算字段（origin_name 存表达式） */
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 
    private Integer extField;

    /** 字段长度（文本类超长截断；NULL=不限制） //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
    private Integer fieldLength;

    /** 主键标记（1=主键，每表至多一个） //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
    private Integer isPrimary;
}
