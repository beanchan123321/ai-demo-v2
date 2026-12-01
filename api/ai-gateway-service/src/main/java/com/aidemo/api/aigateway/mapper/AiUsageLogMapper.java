package com.aidemo.api.aigateway.mapper;

import com.aidemo.api.aigateway.entity.AiUsageLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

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

    @Select("""
            SELECT
                COUNT(*) AS totalCalls,
                COALESCE(SUM(CASE WHEN status = 'SUCCESS' THEN 1 ELSE 0 END), 0) AS successCalls,
                COALESCE(SUM(input_tokens), 0) AS totalInputTokens,
                COALESCE(SUM(output_tokens), 0) AS totalOutputTokens,
                COALESCE(ROUND(AVG(latency_ms), 0), 0) AS avgLatencyMs
            FROM ai_usage_log
            WHERE tenant_id = #{tenantId}
              AND created_at >= DATE_SUB(NOW(), INTERVAL #{days} DAY)
            """)
    Map<String, Object> selectSummaryByTenant(@Param("tenantId") Long tenantId, @Param("days") int days);

    @Select("""
            SELECT
                DATE_FORMAT(created_at, '%Y-%m-%d') AS day,
                COUNT(*) AS calls,
                COALESCE(SUM(input_tokens + output_tokens), 0) AS tokens
            FROM ai_usage_log
            WHERE tenant_id = #{tenantId}
              AND created_at >= DATE_SUB(NOW(), INTERVAL #{days} DAY)
            GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')
            ORDER BY day ASC
            """)
    List<Map<String, Object>> selectDailyUsageByTenant(@Param("tenantId") Long tenantId, @Param("days") int days);
}
