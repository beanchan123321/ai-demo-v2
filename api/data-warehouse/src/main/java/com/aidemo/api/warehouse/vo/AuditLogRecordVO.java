package com.aidemo.api.warehouse.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 数仓等保审计日志视图对象（对应 Doris dwd_admin_audit_log）
 */
@Data
public class AuditLogRecordVO {

    private Long id;
    private LocalDateTime eventTime;
    private String messageId;
    private String traceId;
    private String requestId;
    private Long operatorId;
    private String operatorName;
    private Long deptId;
    private String deptName;
    private String roleNames;
    private String module;
    private String operation;
    private String description;
    private String httpMethod;
    private String requestUri;
    private String riskLevel;
    private String resourceType;
    private String resourceId;
    private String beforeValue;
    private String afterValue;
    private String requestParams;
    private Integer status;
    private String errorMsg;
    private Long executionTime;
    private String ip;
    private LocalDateTime createTime;
}
