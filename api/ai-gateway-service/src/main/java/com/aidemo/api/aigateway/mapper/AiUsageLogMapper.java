package com.aidemo.api.aigateway.mapper;

import com.aidemo.api.aigateway.entity.AiUsageLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 调用审计日志 Mapper。
 */
@Mapper
public interface AiUsageLogMapper {

    /**
     * 插入 AI 调用审计日志。
     *
     * @param log 日志实体
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO ai_usage_log (
                id, tenant_id, trace_id, caller_service, biz_scene, logic_code,
                actual_model_name, input_tokens, output_tokens, latency_ms, status, error_msg
            ) VALUES (
                #{id}, #{tenantId}, #{traceId}, #{callerService}, #{bizScene}, #{logicCode},
                #{actualModelName}, #{inputTokens}, #{outputTokens}, #{latencyMs}, #{status}, #{errorMsg}
            )
            """)
    int insert(AiUsageLog log);
}
