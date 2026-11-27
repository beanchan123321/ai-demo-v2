package com.aidemo.api.kb.ontology.entity;

import com.aidemo.common.exception.BusinessException;

import java.util.Arrays;

/** 本体属性数据类型白名单。 */
public enum OntDataType {
    STRING, INT, DECIMAL, BOOLEAN, DATE, DATETIME, ENUM;

    public static OntDataType of(String value) {
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(400, "不支持的数据类型: " + value + "，可选 " + Arrays.toString(values()));
        }
    }
}
