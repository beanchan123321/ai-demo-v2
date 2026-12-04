package com.aidemo.api.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * ai-agent-service 运行时配置属性。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai-agent")
@SuppressWarnings("java:S9438")
public class AiAgentProperties {

    private long defaultTenantId = 1L;
    private String aiGatewayUrl = "http://ai-gateway-service:8093";
    private String kbServiceUrl = "http://kb-service:8092";
    private String monitorServiceUrl = "http://monitor-service:8091";
    private String ontologyServiceUrl = "http://ontology-service:8095";
    private String adminApiUrl = "http://admin-api:8082";
    private String dataWarehouseUrl = "http://data-warehouse:9087";
    private int tokenBudgetPerRun = 32000;
    private int toolTimeoutMs = 15000;
    private String rewriteModelAlias = "intent-fast";
    private double rewriteConfidenceThreshold = 0.7;
}
