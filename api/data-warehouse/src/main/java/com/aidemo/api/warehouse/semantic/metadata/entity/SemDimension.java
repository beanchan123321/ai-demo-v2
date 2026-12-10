package com.aidemo.api.warehouse.semantic.metadata.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 语义层-维度定义，对应表 {@code sem_dimension}。
 */
@Data
public class SemDimension implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 雪花主键ID */
    private Long id;
    /** 所属 sem_model.id */
    private Long modelId;
    /** 维度编码 */
    private String code;
    /** 维度名称 */
    private String name;
    /** 维度类型：TIME/CATEGORICAL/HIERARCHY/GEO/ENTITY_ID */
    private String dimType;
    /** 物理列名或 Doris 维度表达式 */
    private String expr;
    /** 数据类型：STRING/DATE/DATETIME/BIGINT/INT */
    private String dataType;
    /** 是否公共一致性维度: 0=否, 1=是 */
    private Integer isCommon;
    /** 跨模型公共维度对齐键 */
    private String conformedKey;
    /** 可选：维度对应的 Ontology 对象编码 */
    private String ontologyObjectCode;
    /** 枚举值语义映射 JSON */
    private String dictMappingJson;
    /** 关联的 RBAC 行级权限策略键 */
    private String rlsPolicyKey;
    /** 同义词列表 JSON Array */
    private String synonymsJson;
    /** 维度业务说明 */
    private String description;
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
