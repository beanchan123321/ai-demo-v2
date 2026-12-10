package com.aidemo.api.warehouse.semantic.compiler;

import com.aidemo.common.exception.BusinessException;
import lombok.Getter;

import java.util.List;

/**
 * MQL 协议或语义校验失败异常，携带结构化澄清信息（Clarification），供路由器自修复或回退。
 */
@Getter
public class MqlValidationException extends BusinessException {

    private final boolean clarificationRequired;
    private final List<String> suggestions;

    public MqlValidationException(String message) {
        this(message, true, List.of());
    }

    public MqlValidationException(String message, boolean clarificationRequired, List<String> suggestions) {
        super(400, message);
        this.clarificationRequired = clarificationRequired;
        this.suggestions = suggestions != null ? suggestions : List.of();
    }
}
