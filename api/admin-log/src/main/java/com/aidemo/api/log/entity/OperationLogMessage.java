// SEC-018/N5：消息体补充 requestId（网关 X-Request-Id）供落库串链
// 2026-12-03：补齐等保审计最小字段超集（源头单写，数仓清洗派生 dwd_admin_audit_log）
package com.aidemo.api.log.entity;

import lombok.Data;

/**
 * RocketMQ 操作日志消息体
 */
@Data
public class OperationLogMessage {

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

    /** 请求参数 */
    private String requestParams;

    /** 执行耗时(毫秒) */
    private Long executionTime;

    /** 操作状态 (0:失败, 1:成功) */
    private Integer status;

    /** 错误信息 */
    private String errorMsg;

    /** 操作人ID */
    private Long operatorId;

    /** 操作人用户名 */
    private String operatorName;

    /** 请求IP */
    private String ip;

    /** 网关请求ID（X-Request-Id，生产端已截 64 字符） */
    private String requestId;

    /** 是否属于等保审计事件 (0:否, 1:是) */
    private Integer isAudit;

    /** 风险等级 (LOW / MEDIUM / HIGH) */
    private String riskLevel;

    /** 操作对象类型 (如 SYS_USER / SYS_ROLE / SYS_CONFIG) */
    private String resourceType;

    /** 操作对象主键或业务标识 */
    private String resourceId;

    /** 变更前关键快照（已脱敏） */
    private String beforeValue;

    /** 变更后关键快照（已脱敏） */
    private String afterValue;

    /** 全链路追踪ID */
    private String traceId;
}
