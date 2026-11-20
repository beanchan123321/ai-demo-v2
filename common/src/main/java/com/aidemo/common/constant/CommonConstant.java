//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1118：常量类补私有构造隐藏隐式公共构造器
package com.aidemo.common.constant;

/**
 * 通用常量类
 */
public class CommonConstant {

    private CommonConstant() {
    }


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
}
