package com.aidemo.api.aigateway.controller;

import com.aidemo.api.aigateway.service.AiCallAuditService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI 调用审计与成本看板接口（严格租户隔离，统一 POST 防 URL 泄露，严禁返回明文 Prompt/响应正文）。
 */
@OperationLog(module = "AI 设置", operation = "调用审计与成本")
@RestController
@RequestMapping("/api/ai-gateway/audit")
@RequiredArgsConstructor
public class AiCallAuditController {

    private final AiCallAuditService auditService;

    @Value("${ai-gateway.default-tenant-id:1}")
    private Long defaultTenantId;

    public record AuditOverviewReq(Integer days) {}

    public record AuditLogsReq(String status, String modelAlias, Integer days, Integer page, Integer size) {}

    @OperationLog(module = "AI 设置", operation = "查询审计概览", description = "统计调用量、Token消耗、估算成本、P95延迟与护栏拦截数")
    @PostMapping("/overview")
    public Result<Map<String, Object>> overview(@RequestBody(required = false) AuditOverviewReq req,
                                                HttpServletRequest request) {
        Integer days = req != null ? req.days() : null;
        return Result.success(auditService.overview(resolveTenantId(request), days));
    }

    @OperationLog(module = "AI 设置", operation = "分页查询审计明细", description = "按状态与模型别名分页查询AI调用审计记录")
    @PostMapping("/logs")
    public Result<Map<String, Object>> logs(@RequestBody(required = false) AuditLogsReq req,
                                            HttpServletRequest request) {
        String status = req != null ? req.status() : null;
        String modelAlias = req != null ? req.modelAlias() : null;
        Integer days = req != null ? req.days() : null;
        Integer page = req != null ? req.page() : null;
        Integer size = req != null ? req.size() : null;
        return Result.success(auditService.pageLogs(resolveTenantId(request), status, modelAlias, days, page, size));
    }

    private Long resolveTenantId(HttpServletRequest request) {
        String raw = request != null ? request.getHeader("X-Tenant-Id") : null;
        if (StringUtils.hasText(raw)) {
            try {
                return Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {
                return defaultTenantId;
            }
        }
        return defaultTenantId;
    }
}
