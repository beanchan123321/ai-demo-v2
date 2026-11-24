package com.aidemo.api.monitor.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.converter.StringMessageConverter;

/**
 * RocketMQ 手动配置（参考 admin-api）
 * 由于 rocketmq-spring-boot-starter 2.3.2 的自动配置在 Spring Boot 4.x 下会阻塞启动，
 * 此处手动创建可选的 RocketMQTemplate Bean，通过 OperationLogAspect 等间接使用
 */
@Slf4j
@Configuration
public class RocketMQConfig {

    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;

    @Value("${rocketmq.producer.group:monitor-notification-group}")
    private String producerGroup;

    @Bean
    public MessageConverter rocketMQMessageConverter() {
        return new StringMessageConverter();
    }

    @Bean
    @ConditionalOnProperty(name = "rocketmq.enabled", havingValue = "true", matchIfMissing = false)
    public DefaultMQProducer defaultMQProducer() {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(3000);
        producer.setMaxMessageSize(4194304);
        producer.setCompressMsgBodyOverHowmuch(4096);
        producer.setRetryTimesWhenSendFailed(2);
        producer.setRetryTimesWhenSendAsyncFailed(2);
        producer.setVipChannelEnabled(false);
        log.info("RocketMQ 生产者 Bean 创建完成：nameServer={}, group={}", nameServer, producerGroup);
        return producer;
    }

    @Bean
    @ConditionalOnProperty(name = "rocketmq.enabled", havingValue = "true", matchIfMissing = false)
    public RocketMQTemplate rocketMQTemplate(DefaultMQProducer producer) {
        RocketMQTemplate template = new RocketMQTemplate();
        template.setProducer(producer);
        template.setMessageConverter(rocketMQMessageConverter());
        log.info("RocketMQTemplate Bean 创建成功");
        return template;
    }
}
