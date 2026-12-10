package com.aidemo.api.warehouse.entity;
import lombok.Data;
import java.time.LocalDateTime;
/**
 * 字段扩展元数据实体类，对应表 dw_dataset_field_meta。
 * <p>用于存储数据集字段的扩展元数据信息，包括显示名、别名、枚举值、敏感性标记和索引状态等，
 * 支持 Schema Discovery 功能，为数据治理和字段智能推荐提供基础。</p>
 *
 * @see DwDatasetField
 */
@Data
public class DwDatasetFieldMeta {
    /** 主键ID */
    private Long id;
    
    /** 关联的数据集ID，对应 dw_dataset_table.id */
    private Long datasetId;
    
    /** 字段名，对应 dw_dataset_field.originName */
    private String fieldName;
    
    /** 字段显示名 */
    private String displayName;
    
    /** 字段别名，用于查询时替代显示 */
    private String alias;
    
    /** 枚举值列表，JSON数组格式，如 ["value1","value2"] */
    private String enumValues;
    
    /** 是否敏感字段: 0=否, 1=是 */
    private Integer isSensitive;

    /** 敏感级别: NONE / PII / CREDENTIAL */
    private String sensitiveLevel;

    /** 同步时是否已脱敏: 0=原值, 1=已脱敏 */
    private Integer isMasked;

    /** 脱敏规则: PHONE_MASK / EMAIL_MASK / ID_CARD_MASK / NAME_MASK / HASH_SHA256 */
    private String maskRule;
    
    /** 是否已建索引: 0=否, 1=是 */
    private Integer isIndexed;
    
    /** 字段详细描述 */
    private String description;

    /**
     * 语义角色声明，取值见 {@link com.aidemo.api.warehouse.enums.SemanticRole}。
     * <p>null/空 表示未声明，下游按字段类型与分组推断并标记 roleSource=INFERRED。
     */
    private String semanticRole;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
