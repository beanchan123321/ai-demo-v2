//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.converter.ByteArrayMessageConverter;
import org.springframework.messaging.converter.CompositeMessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.converter.StringMessageConverter;

import java.util.List;

/**
 * RocketMQ 手动配置
 * 由于 rocketmq-spring-boot-starter 2.3.2 的自动配置在 Spring Boot 4.x 下无法自动创建
 * RocketMQTemplate Bean，此处手动创建；未配置 rocketmq.name-server 时自动跳过（本地无 MQ 环境可正常启动）
 */
@Slf4j
@Configuration
public class RocketMQConfig {

    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;

    @Value("${rocketmq.producer.group:data-warehouse-producer-group}")
    private String producerGroup;

    @Value("${rocketmq.producer.send-message-timeout:3000}")
    private int sendMsgTimeout;

    @Value("${rocketmq.producer.max-message-size:4194304}")
    private int maxMessageSize;

    @Value("${rocketmq.producer.compress-message-body-threshold:4096}")
    private int compressMessageBodyThreshold;

    @Value("${rocketmq.producer.retry-times-when-send-failed:2}")
    private int retryTimesWhenSendFailed;

    @Bean
    @Primary
    public MessageConverter rocketMQMessageConverter() {
        return new CompositeMessageConverter(List.of(
                new ByteArrayMessageConverter(),
                new StringMessageConverter()));
    }

    @Bean
    @ConditionalOnProperty(name = "rocketmq.name-server")
    public DefaultMQProducer defaultMQProducer() {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(sendMsgTimeout);
        producer.setMaxMessageSize(maxMessageSize);
        producer.setCompressMsgBodyOverHowmuch(compressMessageBodyThreshold);
        producer.setRetryTimesWhenSendFailed(retryTimesWhenSendFailed);
        producer.setRetryTimesWhenSendAsyncFailed(retryTimesWhenSendFailed);
        producer.setVipChannelEnabled(false);
        log.info("RocketMQ 生产者 Bean 创建完成: nameServer={}, group={}", nameServer, producerGroup);
        return producer;
    }

    @Bean
    @ConditionalOnProperty(name = "rocketmq.name-server")
    public RocketMQTemplate rocketMQTemplate(DefaultMQProducer producer, MessageConverter messageConverter) {
        RocketMQTemplate template = new RocketMQTemplate();
        template.setProducer(producer);
        template.setMessageConverter(messageConverter);
        log.info("RocketMQTemplate Bean 创建成功");
        return template;
    }
}
