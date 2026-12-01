package com.aidemo.api.ontology.config;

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
 * RocketMQ 手动配置（未配置 rocketmq.name-server 时自动跳过，本地无 MQ 环境可正常启动）。
 */
@Slf4j
@Configuration
public class RocketMQConfig {

    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;

    @Value("${rocketmq.producer.group:ontology-service-producer-group}")
    private String producerGroup;

    @Value("${rocketmq.producer.send-message-timeout:3000}")
    private int sendMsgTimeout;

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
