package com.aidemo.api.warehouse.semantic.metadata.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 语义层-语义模型定义，对应表 {@code sem_model}。
 */
@Data
public class SemModel implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 雪花主键ID */
    private Long id;
    /** 模型唯一编码 */
    private String code;
    /** 模型中文名称 */
    private String name;
    /** 业务描述 */
    private String description;
    /** 绑定的底层 dw_dataset_table.id */
    private Long datasetId;
    /** 可选：关联的 Ontology OntClass.code */
    private String ontologyObjectCode;
    /** 底层数据集主键列名 */
    private String primaryKeyCol;
    /** 默认时间分区/统计列名 */
    private String defaultTimeCol;
    /** 模型级固定过滤条件 */
    private String defaultFilterSql;
    /** 审批状态：DRAFT/PENDING_APPROVAL/PUBLISHED/REJECTED/OFFLINE */
    private String approvalStatus;
    /** 发布版本号 */
    private Integer version;
    /** 审批人 */
    private String approvedBy;
    /** 审批时间 */
    private LocalDateTime approvedAt;
    /** 创建人 */
    private String createBy;
    /** 更新人 */
    private String updateBy;
    /** 创建时间 */
    private LocalDateTime createTime;
    /** 更新时间 */
    private LocalDateTime updateTime;
    /** 逻辑删除标记: 0=正常, 1=已删除 */
    private Integer deleted;
}
