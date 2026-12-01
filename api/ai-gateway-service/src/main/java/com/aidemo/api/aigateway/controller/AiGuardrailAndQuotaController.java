package com.aidemo.api.aigateway.controller;

import com.aidemo.api.aigateway.entity.AiTenantQuota;
import com.aidemo.api.aigateway.mapper.AiTenantQuotaMapper;
import com.aidemo.api.aigateway.mapper.AiUsageLogMapper;
import com.aidemo.api.aigateway.service.GuardrailService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * AI 设置：全局安全护栏策略、租户配额与 Token 消耗概览接口。
 */
@OperationLog(module = "AI 设置", operation = "护栏与配额")
@RestController
@RequestMapping("/api/ai-gateway/settings")
@RequiredArgsConstructor
public class AiGuardrailAndQuotaController {

    private static final int DEFAULT_QPS_LIMIT = 20;
    private static final long DEFAULT_DAILY_TOKEN_LIMIT = 1_000_000L;

    private final GuardrailService guardrailService;
    private final AiTenantQuotaMapper quotaMapper;
    private final AiUsageLogMapper usageLogMapper;
    private final SnowflakeIdGenerator idGenerator;

    @Value("${ai-gateway.default-tenant-id:1}")
    private Long defaultTenantId;

    public record GuardrailUpdateReq(
            Boolean jailbreakEnabled,
            Boolean outputSanitizeEnabled,
            List<String> blockedWords
    ) {}

    public record QuotaUpdateReq(
            Integer qpsLimit,
            Long dailyTokenLimit,
            Integer isEnabled
    ) {}

    public record QuotaQueryReq(Integer days) {}

    @OperationLog(module = "AI 设置", operation = "查询安全护栏策略", description = "查询全局注入拦截、输出脱敏开关与内置规则清单")
    @PostMapping("/guardrail")
    public Result<GuardrailService.GuardrailConfigVO> getGuardrail() {
        return Result.success(guardrailService.getConfig());
    }

    @OperationLog(module = "AI 设置", operation = "更新安全护栏策略", description = "保存越狱拦截、输出脱敏开关与自定义违禁词")
    @PostMapping("/guardrail/update")
    public Result<GuardrailService.GuardrailConfigVO> updateGuardrail(@RequestBody GuardrailUpdateReq req) {
        return Result.success(guardrailService.updateConfig(
                req != null ? req.jailbreakEnabled() : null,
                req != null ? req.outputSanitizeEnabled() : null,
                req != null ? req.blockedWords() : null
        ));
    }

    @OperationLog(module = "AI 设置", operation = "查询租户配额概览", description = "查询租户 QPS/日Token限额及近N天用量趋势")
    @PostMapping("/quota")
    public Result<Map<String, Object>> getQuotaOverview(HttpServletRequest request,
                                                        @RequestBody(required = false) QuotaQueryReq req) {
        int days = req != null && req.days() != null ? req.days() : 7;
        Long tenantId = resolveTenantId(request);
        int boundedDays = Math.max(1, Math.min(days, 90));
        AiTenantQuota quota = quotaMapper.selectByTenant(tenantId);
        int qps = quota != null && quota.getQpsLimit() != null ? quota.getQpsLimit() : DEFAULT_QPS_LIMIT;
        long dailyLimit = quota != null && quota.getDailyTokenLimit() != null
                ? quota.getDailyTokenLimit() : DEFAULT_DAILY_TOKEN_LIMIT;
        int enabled = quota != null && quota.getIsEnabled() != null ? quota.getIsEnabled() : 1;

        Map<String, Object> summary = usageLogMapper.selectSummaryByTenant(tenantId, boundedDays);
        List<Map<String, Object>> daily = usageLogMapper.selectDailyUsageByTenant(tenantId, boundedDays);

        return Result.success(Map.of(
                "tenantId", tenantId,
                "qpsLimit", qps,
                "dailyTokenLimit", dailyLimit,
                "isEnabled", enabled,
                "summary", summary != null ? summary : Map.of(),
                "dailyUsage", daily != null ? daily : List.of()
        ));
    }

    @OperationLog(module = "AI 设置", operation = "更新租户配额", description = "调整租户 QPS 上限、日 Token 限额与启用状态")
    @PostMapping("/quota/update")
    public Result<Map<String, Object>> updateQuota(HttpServletRequest request,
                                                   @RequestBody QuotaUpdateReq req) {
        Long tenantId = resolveTenantId(request);
        int qps = req != null && req.qpsLimit() != null ? Math.max(1, Math.min(req.qpsLimit(), 10_000)) : DEFAULT_QPS_LIMIT;
        long dailyLimit = req != null && req.dailyTokenLimit() != null
                ? Math.max(1_000L, Math.min(req.dailyTokenLimit(), 1_000_000_000L)) : DEFAULT_DAILY_TOKEN_LIMIT;
        int enabled = req != null && Integer.valueOf(0).equals(req.isEnabled()) ? 0 : 1;

        AiTenantQuota existing = quotaMapper.selectByTenant(tenantId);
        if (existing == null) {
            AiTenantQuota created = new AiTenantQuota();
            created.setId(idGenerator.nextId());
            created.setTenantId(tenantId);
            created.setQpsLimit(qps);
            created.setDailyTokenLimit(dailyLimit);
            created.setIsEnabled(enabled);
            quotaMapper.insert(created);
        } else {
            existing.setQpsLimit(qps);
            existing.setDailyTokenLimit(dailyLimit);
            existing.setIsEnabled(enabled);
            quotaMapper.updateById(existing);
        }
        return getQuotaOverview(request, new QuotaQueryReq(7));
    }

    private Long resolveTenantId(HttpServletRequest request) {
        String header = request.getHeader("X-Tenant-Id");
        if (StringUtils.hasText(header)) {
            try {
                return Long.parseLong(header.trim());
            } catch (NumberFormatException ignored) {
                return defaultTenantId;
            }
        }
        return defaultTenantId;
    }
}
