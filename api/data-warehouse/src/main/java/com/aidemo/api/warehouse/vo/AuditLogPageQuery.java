package com.aidemo.api.warehouse.vo;

import lombok.Data;

/**
 * 数仓等保审计日志查询条件（查询 Doris dwd_admin_audit_log）
 */
@Data
public class AuditLogPageQuery {

    private Integer pageNum = 1;
    private Integer pageSize = 20;
    private String startTime;
    private String endTime;
    private String operatorName;
    private String riskLevel;
    private String resourceType;
    private Integer status;
    private String traceId;
    private String keyword;
}
