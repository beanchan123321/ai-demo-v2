package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiUsageLog;
import com.aidemo.api.aigateway.mapper.AiUsageLogMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * AI 调用审计日志异步落盘服务（支持 trace_id 与 BLOCKED 状态）。
 */
@Slf4j
@Service
public class UsageLogService {

    private static final int ERROR_MSG_MAX_LEN = 500;

    private final AiUsageLogMapper usageLogMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final AiCallAuditService callAuditService;

    /** 兼容 2 参构造器（单测/无新审计表场景）。 */
    public UsageLogService(AiUsageLogMapper usageLogMapper, SnowflakeIdGenerator idGenerator) {
        this(usageLogMapper, idGenerator, null);
    }

    @Autowired
    public UsageLogService(AiUsageLogMapper usageLogMapper,
                           SnowflakeIdGenerator idGenerator,
                           @Autowired(required = false) AiCallAuditService callAuditService) {
        this.usageLogMapper = usageLogMapper;
        this.idGenerator = idGenerator;
        this.callAuditService = callAuditService;
    }

    /**
     * 兼容旧调用的异步落盘入口（不带 traceId）。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param logicCode 逻辑模型编码
     * @param actualModelName 实际模型名
     * @param inputTokens 输入 Token 数
     * @param outputTokens 输出 Token 数
     * @param latencyMs 调用耗时（毫秒）
     * @param status 状态（SUCCESS/FAILED/BLOCKED）
     * @param errorMsg 错误信息
     */
    @Async
    public void recordAsync(Long tenantId,
                            String callerService,
                            String bizScene,
                            String logicCode,
                            String actualModelName,
                            int inputTokens,
                            int outputTokens,
                            long latencyMs,
                            String status,
                            String errorMsg) {
        recordAsync(tenantId, null, callerService, bizScene, logicCode,
                actualModelName, inputTokens, outputTokens, latencyMs, status, errorMsg);
    }

    /**
     * 异步落盘 AI 调用审计日志，写入失败仅告警不阻断主流程。
     *
     * @param tenantId 租户 ID
     * @param traceId 全链路追踪 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param logicCode 逻辑模型编码
     * @param actualModelName 实际模型名
     * @param inputTokens 输入 Token 数
     * @param outputTokens 输出 Token 数
     * @param latencyMs 调用耗时（毫秒）
     * @param status 状态（SUCCESS/FAILED/BLOCKED）
     * @param errorMsg 错误信息
     */
    @Async
    public void recordAsync(Long tenantId,
                            String traceId,
                            String callerService,
                            String bizScene,
                            String logicCode,
                            String actualModelName,
                            int inputTokens,
                            int outputTokens,
                            long latencyMs,
                            String status,
                            String errorMsg) {
        try {
            AiUsageLog entry = new AiUsageLog();
            entry.setId(idGenerator.nextId());
            entry.setTenantId(tenantId);
            entry.setTraceId(traceId);
            entry.setCallerService(callerService);
            entry.setBizScene(bizScene);
            entry.setLogicCode(logicCode);
            entry.setActualModelName(actualModelName);
            entry.setInputTokens(inputTokens);
            entry.setOutputTokens(outputTokens);
            entry.setLatencyMs(latencyMs);
            entry.setStatus(status);
            entry.setErrorMsg(truncate(errorMsg, ERROR_MSG_MAX_LEN));
            usageLogMapper.insert(entry);
            if (callAuditService != null) {
                String callType = inferCallType(bizScene, logicCode);
                String guardrailAction = "BLOCKED".equalsIgnoreCase(status) ? "BLOCK" : "NONE";
                String errorCode = "SUCCESS".equalsIgnoreCase(status) ? null : truncate(status, 64);
                callAuditService.recordAuditAsync(
                        tenantId, null, traceId, logicCode, callType,
                        inputTokens, outputTokens, latencyMs, status, guardrailAction, errorCode);
            }
        } catch (RuntimeException ex) {
            log.warn("异步写入 ai_usage_log 失败: {}", ex.getMessage());
        }
    }

    private static String inferCallType(String bizScene, String logicCode) {
        String combined = ((bizScene != null ? bizScene : "") + " " + (logicCode != null ? logicCode : "")).toLowerCase();
        if (combined.contains("embed")) {
            return "EMBEDDING";
        }
        if (combined.contains("rerank")) {
            return "RERANK";
        }
        return "CHAT";
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }
}
