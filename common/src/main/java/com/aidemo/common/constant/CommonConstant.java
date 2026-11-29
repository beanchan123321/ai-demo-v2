package com.aidemo.common.constant;

/**
 * 通用常量类
 */
public final class CommonConstant {

    /**
     * UTF-8 字符集
     */
    public static final String UTF8 = "UTF-8";

    /**
     * GBK 字符集
     */
    public static final String GBK = "GBK";

    /**
     * 成功状态码
     */
    public static final Integer SUCCESS = 200;

    /**
     * 失败状态码
     */
    public static final Integer FAIL = 500;

    /**
     * 未授权状态码
     */
    public static final Integer UNAUTHORIZED = 401;

    /**
     * 禁止访问状态码
     */
    public static final Integer FORBIDDEN = 403;

    /**
     * 未找到状态码
     */
    public static final Integer NOT_FOUND = 404;

    /**
     * 默认页码
     */
    public static final Integer DEFAULT_PAGE_NUM = 1;

    /**
     * 默认每页数量
     */
    public static final Integer DEFAULT_PAGE_SIZE = 10;

    /**
     * 最大每页数量
     */
    public static final Integer MAX_PAGE_SIZE = 100;

    /** 纯静态常量类，禁止实例化 */
    private CommonConstant() {
    }
}
