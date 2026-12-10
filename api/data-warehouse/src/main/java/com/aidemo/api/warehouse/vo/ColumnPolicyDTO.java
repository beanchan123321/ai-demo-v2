package com.aidemo.api.warehouse.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 单列同步与脱敏策略配置。
 */
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ColumnPolicyDTO {
    /** 源表列名 */
    private String columnName;
    /** 同步动作：SYNC(原值同步) / MASK(脱敏同步) / EXCLUDE(忽略同步) */
    private String action;
    /** 脱敏规则：PHONE_MASK / EMAIL_MASK / ID_CARD_MASK / NAME_MASK / HASH_SHA256 */
    private String maskRule;
    /** 脱敏参数（如 saltKeyRef，严禁在此存放明文盐值） */
    private Map<String, Object> maskParams;
    /** 敏感分级：NONE / PII / CREDENTIAL */
    private String sensitiveLevel;
    /** 敏感标签（可选，如 PHONE / EMAIL / PASSWORD） */
    private String sensitiveTag;
}
