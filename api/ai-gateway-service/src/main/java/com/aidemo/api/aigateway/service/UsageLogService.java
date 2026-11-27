package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiUsageLog;
import com.aidemo.api.aigateway.mapper.AiUsageLogMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * AI 调用审计日志异步落盘服务（支持 trace_id 与 BLOCKED 状态）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UsageLogService {

    private final AiUsageLogMapper usageLogMapper;
    private final SnowflakeIdGenerator idGenerator;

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
            entry.setErrorMsg(truncate(errorMsg, 500));
            usageLogMapper.insert(entry);
        } catch (Exception ex) {
            log.warn("异步写入 ai_usage_log 失败: {}", ex.getMessage());
        }
    }

    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }
}
