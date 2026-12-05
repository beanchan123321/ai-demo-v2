package com.aidemo.api.ontology.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ontology-service 运行时配置属性。
 */
@Data
@Slf4j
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

    /** 本体类审批状态不满足运行时要求时的消息键。 */
    public static final String MSG_CLASS_NOT_APPROVED = "class-not-approved";

    /** 写侧提交的审批状态不在允许取值内时的消息键。 */
    public static final String MSG_APPROVAL_STATUS_INVALID = "approval-status-invalid";

    /** 审批门禁已启用但未配置允许状态时的消息键（fail-closed，避免静默放行或静默全拒）。 */
    public static final String MSG_APPROVAL_GATE_UNCONFIGURED = "approval-gate-unconfigured";

    /** 新建本体类时初始审批状态缺失或不在允许状态集合内时的消息键。 */
    public static final String MSG_APPROVAL_INITIAL_STATUS_MISSING = "approval-initial-status-missing";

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
    /** 本体类审批门禁：审批状态参与运行时判定，避免治理字段退化为展示字段。 */
    private Approval approval = new Approval();

    /**
     * 按配置的消息键渲染文案。
     *
     * <p>文案模板的权威来源是 Nacos {@code ontology-service.yaml}，{@code application.yaml} 只做本地兜底；
     * Java 侧不保留第二份业务话术。键缺失时回落到键名并告警，避免把业务拒绝升级成 500。
     */
    public String renderMessage(String key, String... kv) {
        Map<String, String> templates = this.messages;
        String template = templates == null ? null : templates.get(key);
        if (template == null || template.isBlank()) {
            log.warn("本体消息键未配置: key={}", key);
            return key;
        }
        String rendered = template;
        for (int i = 0; i + 1 < kv.length; i += 2) {
            rendered = rendered.replace("{" + kv[i] + "}", kv[i + 1] == null ? "" : kv[i + 1]);
        }
        return rendered;
    }

    @Data
    public static class Approval {

        /** 是否启用类级审批门禁；默认开启，关闭需显式配置。 */
        private boolean enforce = true;

        /** 新建本体类的初始审批状态；必须是 {@link #statuses} 中的取值，权威值由配置中心下发。 */
        private String initialStatus;

        /** 允许参与语义上下文、预览、动作分派与发现目录的审批状态；空集合按未配置处理（fail-closed）。 */
        private List<String> allowedStatuses = new ArrayList<>();

        /** 管理端允许流转到的审批状态（写侧校验）；空集合表示不允许任何流转。 */
        private List<String> statuses = new ArrayList<>();

        /** 是否已下发允许状态集合；未下发时门禁不得静默放行。 */
        public boolean isConfigured() {
            return allowedStatuses != null && !allowedStatuses.isEmpty();
        }

        /** 运行时是否允许该审批状态；未启用门禁时全部放行。 */
        public boolean allows(String status) {
            if (!enforce) {
                return true;
            }
            if (status == null || status.isBlank() || !isConfigured()) {
                return false;
            }
            String normalized = status.trim();
            return allowedStatuses.stream()
                    .filter(candidate -> candidate != null)
                    .anyMatch(candidate -> candidate.trim().equalsIgnoreCase(normalized));
        }

        /** 写侧取值是否在允许流转的状态集合内。 */
        public boolean isKnownStatus(String status) {
            if (status == null || status.isBlank() || statuses == null) {
                return false;
            }
            String normalized = status.trim();
            return statuses.stream()
                    .filter(candidate -> candidate != null)
                    .anyMatch(candidate -> candidate.trim().equalsIgnoreCase(normalized));
        }
    }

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
