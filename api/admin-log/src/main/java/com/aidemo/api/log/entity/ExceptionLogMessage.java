//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-018/N5：消息体补充 requestId（网关 X-Request-Id）供落库串链
package com.aidemo.api.log.entity;

import lombok.Data;

/**
 * RocketMQ 操作异常日志消息体
 */
@Data
public class ExceptionLogMessage {

    /** RocketMQ 消息ID（生产端生成，消费端据此幂等去重） */
    private String messageId;

    /** 模块名称 */
    private String module;

    /** 操作类型 */
    private String operation;

    /** 操作描述 */
    private String description;

    /** 请求方法 */
    private String httpMethod;

    /** 请求路径 */
    private String requestUri;

    /** 请求参数(JSON) */
    private String requestParams;

    /** 异常类型(全类名) */
    private String exceptionType;

    /** 异常消息 */
    private String exceptionMessage;

    /** 异常堆栈信息 */
    private String stackTrace;

    /** 操作人ID */
    private Long operatorId;

    /** 操作人用户名 */
    private String operatorName;

    /** 请求IP */
    private String ip;

    /** 网关请求ID（X-Request-Id，生产端已截 64 字符） */
    private String requestId;
}
