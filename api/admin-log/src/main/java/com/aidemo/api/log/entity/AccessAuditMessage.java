//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.log.entity;

import lombok.Data;

/**
 * RocketMQ 越权日志消息体
 */
@Data
public class AccessAuditMessage {

    /** RocketMQ 消息ID（生产端生成，消费端据此幂等去重） */
    private String messageId;

    /** 用户ID */
    private Long userId;

    /** 用户名 */
    private String username;

    /** 访问路径 */
    private String accessUri;

    /** 请求方法 */
    private String httpMethod;

    /** 所需权限编码 */
    private String requiredPerm;

    /** 请求IP */
    private String ip;

    /** 用户代理信息 */
    private String userAgent;

    /** HTTP响应状态码 */
    private Integer statusCode;
    /** 执行耗时（毫秒） */
    private Long executionTime;
    /** 是否成功 */
    private Boolean success;
    /** 日志类型：ACCESS/AUTH_FAILURE */
    private String logType;
    /** 下游服务或网关路由 */
    private String serviceName;
    /** 请求追踪标识 */
    private String requestId;
    /** 脱敏后的查询参数 */
    private String queryString;
    /** 错误信息 */
    private String errorMessage;
}
