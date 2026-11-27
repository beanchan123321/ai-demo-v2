package com.aidemo.api.kb.common;

import com.aidemo.common.exception.BusinessException;

/** 通用校验：对象必须存在（且已按租户过滤）。 */
public final class Checks {

    private Checks() {
    }

    public static <T> T found(T obj, String what) {
        if (obj == null) {
            throw new BusinessException(404, what + "不存在");
        }
        return obj;
    }

    public static int offset(int pageNum, int pageSize) {
        return (pageNum - 1) * pageSize;
    }
}
