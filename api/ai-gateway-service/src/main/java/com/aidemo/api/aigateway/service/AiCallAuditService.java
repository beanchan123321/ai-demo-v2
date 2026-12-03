package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiCallAudit;
import com.aidemo.api.aigateway.mapper.AiCallAuditMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 调用审计与成本统计服务：异步落库（绝不落盘明文 Prompt/响应正文）并提供多维聚合统计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiCallAuditService {

    private static final int DEFAULT_DAYS = 7;
    private static final int MAX_DAYS = 90;
    private static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal ONE_THOUSAND = new BigDecimal("1000");

    private final AiCallAuditMapper auditMapper;
    private final SnowflakeIdGenerator idGenerator;

    /**
     * 异步记录 AI 调用审计元数据（失败仅告警不阻塞正常请求）。
     */
    @Async
    public void recordAuditAsync(Long tenantId,
                                 Long userId,
                                 String traceId,
                                 String modelAlias,
                                 String callType,
                                 int promptTokens,
                                 int completionTokens,
                                 long latencyMs,
                                 String status,
                                 String guardrailAction,
                                 String errorCode) {
        try {
            AiCallAudit entry = buildAuditEntry(
                    tenantId, userId, traceId, modelAlias, callType,
                    promptTokens, completionTokens, latencyMs, status, guardrailAction, errorCode);
            auditMapper.insert(entry);
        } catch (RuntimeException ex) {
            log.warn("异步写入 ai_call_audit 失败（已降级忽略）: {}", ex.getMessage());
        }
    }

    private static final String TYPE_RERANK = "RERANK";
    private static final String STATUS_BLOCKED = "BLOCKED";

    /**
     * 构造审计记录（无明文 Prompt/正文），供同步测试与异步写入共用。
     */
    @SuppressWarnings("java:S107")
    public AiCallAudit buildAuditEntry(Long tenantId,
                                       Long userId,
                                       String traceId,
                                       String modelAlias,
                                       String callType,
                                       int promptTokens,
                                       int completionTokens,
                                       long latencyMs,
                                       String status,
                                       String guardrailAction,
                                       String errorCode) {
        int safePrompt = Math.max(0, promptTokens);
        int safeCompletion = Math.max(0, completionTokens);
        int total = safePrompt + safeCompletion;
        String normType = normalizeCallType(callType);
        String normStatus = normalizeStatus(status);
        String normAction = normalizeGuardrailAction(guardrailAction, normStatus);

        AiCallAudit entry = new AiCallAudit();
        entry.setId(idGenerator.nextId());
        entry.setTraceId(truncate(traceId, 64));
        entry.setTenantId(tenantId != null ? tenantId : 1L);
        entry.setUserId(userId);
        entry.setModelAlias(modelAlias != null && !modelAlias.isBlank() ? truncate(modelAlias, 64) : "unknown");
        entry.setCallType(normType);
        entry.setPromptTokens(safePrompt);
        entry.setCompletionTokens(safeCompletion);
        entry.setTotalTokens(total);
        entry.setEstimatedCost(estimateCost(entry.getModelAlias(), normType, safePrompt, safeCompletion));
        entry.setLatencyMs(Math.max(0L, latencyMs));
        entry.setStatus(normStatus);
        entry.setGuardrailAction(normAction);
        entry.setErrorCode(truncate(errorCode, 64));
        return entry;
    }

    /**
     * 按模型单价估算费用（人民币元 / 千 Token），用于成本看板聚合展示。
     */
    public static BigDecimal estimateCost(String modelAlias, String callType, int promptTokens, int completionTokens) {
        String alias = modelAlias == null ? "" : modelAlias.toLowerCase(Locale.ROOT);
        if ("EMBEDDING".equals(callType) || alias.contains("embed")) {
            return perThousandCost(promptTokens, "0.0007").setScale(6, RoundingMode.HALF_UP);
        }
        if (TYPE_RERANK.equals(callType) || alias.contains("rerank")) {
            return perThousandCost(promptTokens, "0.0010").setScale(6, RoundingMode.HALF_UP);
        }
        if (alias.contains("strong") || alias.contains("max") || alias.contains("gpt-4")) {
            BigDecimal in = perThousandCost(promptTokens, "0.0200");
            BigDecimal out = perThousandCost(completionTokens, "0.0600");
            return in.add(out).setScale(6, RoundingMode.HALF_UP);
        }
        BigDecimal in = perThousandCost(promptTokens, "0.0020");
        BigDecimal out = perThousandCost(completionTokens, "0.0060");
        return in.add(out).setScale(6, RoundingMode.HALF_UP);
    }

    /**
     * 查询租户指定天数内的审计概览与趋势。
     */
    public Map<String, Object> overview(Long tenantId, Integer days) {
        int safeDays = clampDays(days);
        LocalDateTime since = LocalDateTime.now(ZoneId.systemDefault()).minusDays(safeDays);
        Map<String, Object> summary = auditMapper.selectOverview(tenantId, since);
        long totalCalls = toLong(summary != null ? summary.get("totalCalls") : null);
        long totalTokens = toLong(summary != null ? summary.get("totalTokens") : null);
        long totalPromptTokens = toLong(summary != null ? summary.get("totalPromptTokens") : null);
        long totalCompletionTokens = toLong(summary != null ? summary.get("totalCompletionTokens") : null);
        BigDecimal totalCost = toDecimal(summary != null ? summary.get("totalCost") : null);
        long failedCalls = toLong(summary != null ? summary.get("failedCalls") : null);
        long guardrailHits = toLong(summary != null ? summary.get("guardrailHits") : null);

        List<Long> latencies = auditMapper.selectLatencies(tenantId, since);
        long p95LatencyMs = computeP95(latencies);
        double failureRate = totalCalls > 0
                ? BigDecimal.valueOf(failedCalls * 100.0 / totalCalls).setScale(2, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", safeDays);
        result.put("totalCalls", totalCalls);
        result.put("totalTokens", totalTokens);
        result.put("totalPromptTokens", totalPromptTokens);
        result.put("totalCompletionTokens", totalCompletionTokens);
        result.put("totalCost", totalCost);
        result.put("p95LatencyMs", p95LatencyMs);
        result.put("failedCalls", failedCalls);
        result.put("failureRate", failureRate);
        result.put("guardrailHits", guardrailHits);
        result.put("dailyTrend", auditMapper.selectDailyTrend(tenantId, since));
        result.put("modelBreakdown", auditMapper.selectModelBreakdown(tenantId, since));
        return result;
    }

    /**
     * 分页查询租户审计明细（有界分页，严格租户隔离）。
     */
    public Map<String, Object> pageLogs(Long tenantId,
                                        String status,
                                        String modelAlias,
                                        Integer days,
                                        Integer page,
                                        Integer size) {
        int safeDays = clampDays(days);
        int safePage = page == null || page < 1 ? 1 : page;
        int safeSize = size == null || size < 1 ? 20 : Math.min(size, MAX_PAGE_SIZE);
        int offset = (safePage - 1) * safeSize;
        LocalDateTime since = LocalDateTime.now(ZoneId.systemDefault()).minusDays(safeDays);
        String cleanStatus = status != null && !status.isBlank() ? status.trim().toUpperCase(Locale.ROOT) : null;
        String cleanAlias = modelAlias != null && !modelAlias.isBlank() ? modelAlias.trim() : null;

        long total = auditMapper.countLogs(tenantId, since, cleanStatus, cleanAlias);
        List<AiCallAudit> items = total > 0
                ? auditMapper.selectLogsPage(tenantId, since, cleanStatus, cleanAlias, safeSize, offset)
                : List.of();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("items", items);
        return result;
    }

    public static long computeP95(List<Long> sortedLatencies) {
        if (sortedLatencies == null || sortedLatencies.isEmpty()) {
            return 0L;
        }
        int idx = (int) Math.ceil(sortedLatencies.size() * 0.95) - 1;
        idx = Math.max(0, Math.min(idx, sortedLatencies.size() - 1));
        Long val = sortedLatencies.get(idx);
        return val != null ? val : 0L;
    }

    private static BigDecimal perThousandCost(int tokens, String unitPrice) {
        if (tokens <= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(tokens)
                .divide(ONE_THOUSAND, 6, RoundingMode.HALF_UP)
                .multiply(new BigDecimal(unitPrice));
    }

    private static int clampDays(Integer days) {
        if (days == null || days < 1) {
            return DEFAULT_DAYS;
        }
        return Math.min(days, MAX_DAYS);
    }

    private static String normalizeCallType(String callType) {
        if (callType == null || callType.isBlank()) {
            return "CHAT";
        }
        String up = callType.trim().toUpperCase(Locale.ROOT);
        if (up.contains("EMBED")) {
            return "EMBEDDING";
        }
        if (up.contains(TYPE_RERANK)) {
            return TYPE_RERANK;
        }
        return "CHAT";
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "SUCCESS";
        }
        String up = status.trim().toUpperCase(Locale.ROOT);
        if ("FAILED".equals(up) || "ERROR".equals(up)) {
            return "ERROR";
        }
        if (STATUS_BLOCKED.equals(up)) {
            return STATUS_BLOCKED;
        }
        return "SUCCESS";
    }

    private static String normalizeGuardrailAction(String guardrailAction, String status) {
        if (guardrailAction != null && !guardrailAction.isBlank()) {
            return guardrailAction.trim().toUpperCase(Locale.ROOT);
        }
        return STATUS_BLOCKED.equals(status) ? "BLOCK" : "NONE";
    }

    private static long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : 0L;
    }

    private static BigDecimal toDecimal(Object val) {
        if (val instanceof BigDecimal bd) {
            return bd.setScale(6, RoundingMode.HALF_UP);
        }
        if (val instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue()).setScale(6, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }
}
