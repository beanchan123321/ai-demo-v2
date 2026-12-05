package com.aidemo.api.agent.client;

import com.aidemo.api.agent.service.ToolResponseCache;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.MessageModel;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 监听 RocketMQ 本体变更事件并刷新 ai-agent-service 本地本体工具缓存。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "rocketmq.name-server")
@RocketMQMessageListener(
        topic = "ontology-changed-events",
        consumerGroup = "agent-ontology-sync-group",
        messageModel = MessageModel.BROADCASTING
)
public class OntologyChangedConsumer implements RocketMQListener<String> {

    private final ToolResponseCache toolResponseCache;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(String message) {
        try {
            JsonNode node = objectMapper.readTree(message);
            long tenantId = node.path("tenantId").asLong(0L);
            if (tenantId > 0) {
                toolResponseCache.evictTenant(tenantId);
                log.info("ai-agent-service 收到 OntologyChangedEvent，已刷新租户本体缓存: tenantId={}", tenantId);
            }
        } catch (Exception ex) {
            log.warn("处理 OntologyChangedEvent 失败: err={}", ex.getMessage());
        }
    }
}
