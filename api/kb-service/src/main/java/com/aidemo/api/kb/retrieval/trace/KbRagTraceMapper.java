package com.aidemo.api.kb.retrieval.trace;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 全链路 RAG Trace 持久化 Mapper。
 */
public interface KbRagTraceMapper {

    @Insert("""
            INSERT INTO kb_rag_trace (id, tenant_id, trace_id, session_id, kb_id, user_id,
                                      raw_query, rewritten_query, pre_filter_json, recall_detail_json,
                                      rerank_detail_json, prompt_summary, route_target, path_mode, latency_ms)
            VALUES (#{id}, #{tenantId}, #{traceId}, #{sessionId}, #{kbId}, #{userId},
                    #{rawQuery}, #{rewrittenQuery}, #{preFilterJson}, #{recallDetailJson},
                    #{rerankDetailJson}, #{promptSummary}, #{routeTarget}, #{pathMode}, #{latencyMs})
            """)
    int insert(Map<String, Object> row);

    @Select("SELECT * FROM kb_rag_trace WHERE tenant_id = #{tenantId} AND trace_id = #{traceId} LIMIT 1")
    Map<String, Object> selectByTraceId(@Param("tenantId") long tenantId, @Param("traceId") String traceId);

    @Select("""
            SELECT id, trace_id, session_id, kb_id, raw_query, rewritten_query,
                   route_target, path_mode, latency_ms, created_at
            FROM kb_rag_trace
            WHERE tenant_id = #{tenantId}
            ORDER BY id DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> selectRecent(@Param("tenantId") long tenantId, @Param("limit") int limit);
}
