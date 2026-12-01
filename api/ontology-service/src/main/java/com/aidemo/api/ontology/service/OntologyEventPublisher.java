package com.aidemo.api.ontology.service;

import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 本体变更事件发布器：通过 RocketMQ 广播 OntologyChangedEvent，并清理本地/Redis 缓存。
 */
@Slf4j
@Component
public class OntologyEventPublisher {

    public static final String ONTOLOGY_CHANGED_TOPIC = "ontology-changed-events";

    private final OntologyCacheService cacheService;
    private final ObjectMapper objectMapper;
    private RocketMQTemplate rocketMQTemplate;

    public OntologyEventPublisher(OntologyCacheService cacheService, ObjectMapper objectMapper) {
        this.cacheService = cacheService;
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setRocketMQTemplate(RocketMQTemplate rocketMQTemplate) {
        this.rocketMQTemplate = rocketMQTemplate;
    }

    public void publishChanged(long tenantId, String classCode, String eventType, String versionTag) {
        cacheService.evictTenant(tenantId);
        OntologyHubDtos.OntologyChangedEvent event = new OntologyHubDtos.OntologyChangedEvent(
                tenantId, classCode, eventType, versionTag, System.currentTimeMillis());
        if (rocketMQTemplate == null) {
            log.debug("未启用 RocketMQ，跳过发送 OntologyChangedEvent: tenantId={}, type={}", tenantId, eventType);
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(event);
            rocketMQTemplate.convertAndSend(ONTOLOGY_CHANGED_TOPIC, payload);
            log.info("发送 OntologyChangedEvent 成功: tenantId={}, classCode={}, type={}, tag={}",
                    tenantId, classCode, eventType, versionTag);
        } catch (Exception ex) {
            log.warn("发送 OntologyChangedEvent 失败（已清理本地缓存）: tenantId={}, err={}", tenantId, ex.getMessage());
        }
    }
}
