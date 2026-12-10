package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.TenantContext;

import java.util.Map;

/**
 * DAG 节点执行器 SPI（KB / DW 等）。
 */
public interface DagNodeExecutor {

    DagPlan.AgentKind supportedKind();

    AgentEvidence execute(DagPlan.DagNode node,
                          Map<String, Object> resolvedInput,
                          AgentExecutionContext execCtx,
                          TenantContext.Ctx tenantCtx,
                          String traceId);
}
