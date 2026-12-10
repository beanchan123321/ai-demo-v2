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
 * 快通道消费者：300 字切片 + Embedding + ES/Milvus 写入，秒级完成检索可见。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = KbDualLaneMessage.TOPIC_FAST,
        consumerGroup = "kb-fast-index-group",
        consumeThreadMax = 4
)
public class KbFastIndexConsumer implements RocketMQListener<String>, RocketMQPushConsumerLifecycleListener {

    private final KbDualLaneDispatcher dispatcher;
    private final ObjectMapper objectMapper;

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeThreadMin(1);
        consumer.setConsumeThreadMax(4);
    }

    @Override
    public void onMessage(String payload) {
        try {
            KbDualLaneMessage msg = objectMapper.readValue(payload, KbDualLaneMessage.class);
            dispatcher.executeTask(msg);
        } catch (Exception ex) {
            log.error("解析快通道 RocketMQ 消息失败: payload={}, err={}", payload, ex.getMessage());
        }
    }
}
