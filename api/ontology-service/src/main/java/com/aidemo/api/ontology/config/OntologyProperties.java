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

    /**
     * 动作漂移文案键前缀：完整键 = 前缀 + {@code ActionDriftRules} 的原因编码。
     *
     * <p>原因编码是稳定契约，文案模板放配置；Java 侧不写业务话术，换语言或调整措辞只改配置。
     */
    public static final String MSG_ACTION_DRIFT_PREFIX = "action-drift-";

    /** 动作结构校验通过、无漂移时的消息键。 */
    public static final String MSG_ACTION_DRIFT_SYNCED = "action-drift-synced";

    /** SKILL 目标在下游已停用或不存在时的消息键。 */
    public static final String MSG_ACTION_DRIFT_TARGET_DISABLED = "action-drift-target-disabled";

    /** 校验所需下游不可达（结果未知，不能判为漂移）时的消息键。 */
    public static final String MSG_ACTION_DRIFT_DOWNSTREAM_UNREACHABLE = "action-drift-downstream-unreachable";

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
    /** 脱敏策略：只保留可辨识网络段，主机段统一掩码；具体段数由 Nacos 配置覆盖。 */
    private Masking masking = new Masking();
    /** 面向调用方的错误文案模板，键见 {@code MSG_*} 常量；Java 侧不留第二份文案。 */
    private Map<String, String> messages = new LinkedHashMap<>();

    @Data
    public static class Masking {

        private Ip ip = new Ip();
    }

    @Data
    public static class Ip {

        /** IPv4 保留段数，剩余段以 * 掩码；默认保留前 2 段（如 172.20.*.*）。 */
        private int keepSegmentsV4 = 2;

        /** IPv6 保留 hextet 数，剩余以 * 掩码；默认保留前 2 段。 */
        private int keepSegmentsV6 = 2;
    }
}
