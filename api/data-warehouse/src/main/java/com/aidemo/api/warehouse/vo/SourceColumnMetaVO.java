package com.aidemo.api.warehouse.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 源表字段元数据与分级识别建议。
 */
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SourceColumnMetaVO {
    private String columnName;
    private String dataType;
    private String comment;
    private boolean primaryKey;
    private boolean nullable;
    private String defaultValue;
    /** NONE / PII / CREDENTIAL */
    private String sensitiveLevel;
    /** PASSWORD / SECRET / TOKEN / PHONE / EMAIL / ID_CARD / REAL_NAME / BANK_CARD 等 */
    private String sensitiveTag;
    /** SYNC / MASK / EXCLUDE */
    private String recommendedAction;
    /** PHONE_MASK / EMAIL_MASK / ID_CARD_MASK / NAME_MASK / HASH_SHA256 */
    private String recommendedMaskRule;
    /** 目标 Doris 表已存在且该列为 NOT NULL 无默认值时为 true */
    private boolean dorisNotNullWithoutDefault;
}
