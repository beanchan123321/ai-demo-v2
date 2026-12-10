package com.aidemo.api.kb.ingestion.pipeline;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQPushConsumerLifecycleListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 慢通道消费者：限制低并发（consumeThreadMax=2），保护本地 96GB GPU 算力不被批量审批挤占。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = KbDualLaneMessage.TOPIC_SLOW,
        consumerGroup = "kb-slow-semantic-group",
        consumeThreadMax = 2
)
public class KbSlowSemanticConsumer implements RocketMQListener<String>, RocketMQPushConsumerLifecycleListener {

    private final KbDualLaneDispatcher dispatcher;
    private final ObjectMapper objectMapper;

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeThreadMin(1);
        consumer.setConsumeThreadMax(2);
    }

    @Override
    public void onMessage(String payload) {
        try {
            KbDualLaneMessage msg = objectMapper.readValue(payload, KbDualLaneMessage.class);
            dispatcher.executeTask(msg);
        } catch (Exception ex) {
            log.error("解析慢通道 RocketMQ 消息失败: payload={}, err={}", payload, ex.getMessage());
        }
    }
}
