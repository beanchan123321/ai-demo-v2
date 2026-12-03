package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.AuditLogDatasetService;
import com.aidemo.api.warehouse.vo.AuditLogPageQuery;
import com.aidemo.api.warehouse.vo.AuditLogRecordVO;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 等保安全审计数据集查询接口（数据仓库微服务只读暴露 Doris dwd_admin_audit_log）。
 * <p>读查询不加 @OperationLog，避免查审计日志产生自反馈刷屏。</p>
 */
@Slf4j
@Tag(name = "等保安全审计数据集", description = "只读查询 Doris dwd_admin_audit_log 审计数据集")
@RestController
@RequestMapping("/api/warehouse/audit-logs")
@RequiredArgsConstructor
public class AuditLogDatasetController {

    private final AuditLogDatasetService auditLogDatasetService;

    @Operation(summary = "分页查询安全审计日志")
    @PostMapping("/page")
    public Result<PageResult<AuditLogRecordVO>> page(@RequestBody(required = false) AuditLogPageQuery query) {
        return Result.success(auditLogDatasetService.page(query));
    }

    @Operation(summary = "查询安全审计日志详情")
    @PostMapping("/detail")
    public Result<AuditLogRecordVO> detail(@Valid @RequestBody IdSo so) {
        return Result.success(auditLogDatasetService.getDetailById(so.getId()));
    }

    @Operation(summary = "获取安全审计数据集语义与枚举元数据")
    @GetMapping("/meta")
    public Result<Map<String, Object>> meta() {
        return Result.success(auditLogDatasetService.getDatasetMeta());
    }
}
