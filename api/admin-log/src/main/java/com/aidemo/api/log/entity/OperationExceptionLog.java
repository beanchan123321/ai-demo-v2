//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-018/N5：实体补充 requestId 字段（request_id varchar(64)）供网关↔服务审计串链
package com.aidemo.api.log.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作异常日志实体
 * 记录操作过程中发生的异常
 */
@Data
public class OperationExceptionLog {

    /** 主键ID (雪花ID) */
    private Long id;

    /** RocketMQ 消息ID（消费幂等去重键，旧消息可能为 NULL） */
    private String messageId;

    /** 模块名称 (如: 用户管理、角色管理、菜单管理、权限管理) */
    private String module;

    /** 操作类型 (如: add, update, delete, page, getById) */
    private String operation;

    /** 操作描述 */
    private String description;

    /** 请求方法 (GET, POST, PUT, DELETE) */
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

    /** 网关请求ID（X-Request-Id） */
    private String requestId;

    /** 创建时间 */
    private LocalDateTime createTime;
}
