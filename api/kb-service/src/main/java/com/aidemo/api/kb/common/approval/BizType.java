package com.aidemo.api.kb.common.approval;

import com.aidemo.common.exception.BusinessException;

public enum BizType {
    DOC, ONTOLOGY, WIKI;

    public static BizType of(String value) {
        try {
            return valueOf(value.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(400, "不支持的业务类型: " + value);
        }
    }
}
