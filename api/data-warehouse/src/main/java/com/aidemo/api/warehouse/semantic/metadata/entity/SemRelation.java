package com.aidemo.api.warehouse.semantic.metadata.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 语义层-模型关联拓扑定义，对应表 {@code sem_relation}。
 */
@Data
public class SemRelation implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 雪花主键ID */
    private Long id;
    /** 关系唯一编码 */
    private String code;
    /** 左模型 sem_model.id */
    private Long leftModelId;
    /** 右模型 sem_model.id */
    private Long rightModelId;
    /** 连接类型：LEFT/INNER */
    private String joinType;
    /** 基数：1:1/N:1/1:N/N:M（启用前必填） */
    private String cardinality;
    /** 关联键映射 JSON（启用前必填） */
    private String joinKeysJson;
    /** 可选：来源 Ontology OntRelation.code */
    private String ontologyLinkCode;
    /** 来源类型：MANUAL/ONTOLOGY_SYNC */
    private String sourceType;
    /** 状态：ACTIVE/DISABLED */
    private String status;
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
