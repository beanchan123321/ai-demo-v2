package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiAgentRun;
import com.aidemo.api.agent.entity.AiAgentStep;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AiAgentRunMapper {

    int insertRun(AiAgentRun run);

    int updateRun(AiAgentRun run);

    AiAgentRun findRunById(@Param("tenantId") long tenantId, @Param("id") long id);

    List<AiAgentRun> listRuns(@Param("tenantId") long tenantId,
                              @Param("userId") long userId,
                              @Param("agentId") Long agentId,
                              @Param("status") String status,
                              @Param("offset") int offset,
                              @Param("limit") int limit);

    long countRuns(@Param("tenantId") long tenantId,
                   @Param("userId") long userId,
                   @Param("agentId") Long agentId,
                   @Param("status") String status);

    int insertStep(AiAgentStep step);

    int updateStepApproval(@Param("tenantId") long tenantId,
                           @Param("id") long id,
                           @Param("approvalStatus") String approvalStatus,
                           @Param("approvalComment") String approvalComment,
                           @Param("toolResultSummary") String toolResultSummary,
                           @Param("latencyMs") long latencyMs);

    List<AiAgentStep> listStepsByRunId(@Param("tenantId") long tenantId, @Param("runId") long runId);

    AiAgentStep findPendingStep(@Param("tenantId") long tenantId, @Param("runId") long runId, @Param("stepId") Long stepId);

    AiAgentStep findByIdempotencyKey(@Param("tenantId") long tenantId, @Param("idempotencyKey") String idempotencyKey);

    int abortStaleRunningRuns(@Param("cutoff") LocalDateTime cutoff);
}
