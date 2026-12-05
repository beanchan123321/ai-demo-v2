package com.aidemo.api.ontology.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ontology-service 运行时配置属性。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ontology")
@SuppressWarnings("java:S9438")
public class OntologyProperties {

    /** 动作缺少必填槽位时的消息键（权威文案在 Nacos，application.yaml 只做本地兜底）。 */
    public static final String MSG_ACTION_REQUIRED_SLOTS_MISSING = "action-required-slots-missing";

    private long defaultTenantId = 1L;
    private String dataWarehouseUrl = "http://data-warehouse:8084";
    private String monitorServiceUrl = "http://monitor-service:8091";
    private String kbServiceUrl = "http://kb-service:8092";
    private String aiGatewayUrl = "http://ai-gateway-service:8093";
    private String aiAgentServiceUrl = "http://ai-agent-service:8094";
    private String adminApiUrl = "http://admin-api:8081";
    private long cacheLocalTtlSeconds = 30L;
    private long cacheRedisTtlSeconds = 300L;
    private long downstreamTimeoutMs = 12000L;
    /** 面向调用方的错误文案模板，键见 {@code MSG_*} 常量；Java 侧不留第二份文案。 */
    private Map<String, String> messages = new LinkedHashMap<>();
}
