package com.aidemo.api.log.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.converter.StringMessageConverter;

/** 为日志查询接口提供操作日志生产者，兼容 Spring Boot 4 下 starter 未自动创建模板。 */
@Slf4j
@Configuration
public class RocketMQProducerConfig {
    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;
    @Value("${rocketmq.producer.group:admin-log-producer-group}")
    private String producerGroup;
    @Value("${rocketmq.producer.send-message-timeout:3000}")
    private int sendTimeout;

    @Bean
    @Primary
    public MessageConverter rocketMQMessageConverter() {
        return new StringMessageConverter();
    }

    @Bean
    public DefaultMQProducer defaultMQProducer() {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(sendTimeout);
        producer.setVipChannelEnabled(false);
        log.info("日志服务 RocketMQ 生产者已创建: nameServer={}, group={}", nameServer, producerGroup);
        return producer;
    }

    @Bean
    public RocketMQTemplate rocketMQTemplate(DefaultMQProducer producer, MessageConverter converter) {
        RocketMQTemplate template = new RocketMQTemplate();
        template.setProducer(producer);
        template.setMessageConverter(converter);
        return template;
    }
}
