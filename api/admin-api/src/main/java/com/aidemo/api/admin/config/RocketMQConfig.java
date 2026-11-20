//@AI-GEN:2026-11-17 [MOD] by [GLM] ZR（审计 Producer 使用独立 instanceName，与 admin-api 站内信消费者客户端隔离，
// 避免站内信积压时共用 MQClientInstance 导致「操作日志发送失败」）
package com.aidemo.api.admin.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.converter.StringMessageConverter;

/**
 * RocketMQ 手动配置
 * 由于 rocketmq-spring-boot-starter 2.3.2 的自动配置在 Spring Boot 4.x 下无法自动创建
 * RocketMQTemplate Bean，此处手动创建
 */
@Slf4j
@Configuration
public class RocketMQConfig {

    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;

    @Value("${rocketmq.producer.group:admin-api-producer-group}")
    private String producerGroup;

    /**
     * 审计生产者客户端实例名：必须与站内信消费者（默认 DEFAULT 实例）不同，
     * RocketMQ 才会为审计发送建立独立的 MQClientInstance/网络客户端。
     */
    @Value("${rocketmq.producer.instance-name:admin-api-audit-producer}")
    private String producerInstanceName;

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
        return new StringMessageConverter();
    }

    @Bean
    public DefaultMQProducer defaultMQProducer() {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setInstanceName(producerInstanceName);
        producer.setSendMsgTimeout(sendMsgTimeout);
        producer.setMaxMessageSize(maxMessageSize);
        producer.setCompressMsgBodyOverHowmuch(compressMessageBodyThreshold);
        producer.setRetryTimesWhenSendFailed(retryTimesWhenSendFailed);
        producer.setRetryTimesWhenSendAsyncFailed(retryTimesWhenSendFailed);
        producer.setVipChannelEnabled(false);
        log.info("RocketMQ 生产者 Bean 创建完成: nameServer={}, group={}, instance={}",
                nameServer, producerGroup, producerInstanceName);
        return producer;
    }

    @Bean
    public RocketMQTemplate rocketMQTemplate(DefaultMQProducer producer, MessageConverter messageConverter) {
        RocketMQTemplate template = new RocketMQTemplate();
        template.setProducer(producer);
        template.setMessageConverter(messageConverter);
        log.info("RocketMQTemplate Bean 创建成功");
        return template;
    }
}
