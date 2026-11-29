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
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 rocketMQMessageConverter 方法 Javadoc
@Slf4j
@Configuration
public class RocketMQConfig {

    /** 同步发送超时时间（毫秒） */
    private static final int SEND_MSG_TIMEOUT_MS = 3000;
    /** 单条消息最大字节数（4 MiB，RocketMQ 默认值） */
    private static final int MAX_MESSAGE_SIZE_BYTES = 4_194_304;
    /** 消息体压缩阈值（字节） */
    private static final int COMPRESS_THRESHOLD_BYTES = 4096;
    /** 同步发送失败重试次数 */
    private static final int SEND_RETRY_TIMES = 2;
    /** 异步发送失败重试次数 */
    private static final int ASYNC_SEND_RETRY_TIMES = 2;

    @Value("${rocketmq.name-server:localhost:9876}")
    private String nameServer;

    @Value("${rocketmq.producer.group:monitor-notification-group}")
    private String producerGroup;

    /**
     * 消息转换器 Bean：消息体统一按字符串转换（审计日志等纯文本消息）
     *
     * @return 字符串消息转换器
     */
    @Bean
    public MessageConverter rocketMQMessageConverter() {
        return new StringMessageConverter();
    }

    /**
     * 创建 RocketMQ 生产者 Bean。
     *
     * <p>rocketmq-spring-boot-starter 2.3.2 的自动配置在 Spring Boot 4.x 下会阻塞启动，
     * 因此由本配置类手动创建，供 OperationLogAspect 等间接使用。</p>
     *
     * @return 配置好超时、消息上限与重试策略的 RocketMQ 生产者
     */
    @Bean
    @ConditionalOnProperty(name = "rocketmq.enabled", havingValue = "true", matchIfMissing = false)
    public DefaultMQProducer defaultMQProducer() {
        DefaultMQProducer producer = new DefaultMQProducer(producerGroup);
        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(SEND_MSG_TIMEOUT_MS);
        producer.setMaxMessageSize(MAX_MESSAGE_SIZE_BYTES);
        producer.setCompressMsgBodyOverHowmuch(COMPRESS_THRESHOLD_BYTES);
        producer.setRetryTimesWhenSendFailed(SEND_RETRY_TIMES);
        producer.setRetryTimesWhenSendAsyncFailed(ASYNC_SEND_RETRY_TIMES);
        producer.setVipChannelEnabled(false);
        log.info("RocketMQ 生产者 Bean 创建完成：nameServer={}, group={}", nameServer, producerGroup);
        return producer;
    }

    /**
     * 创建 RocketMQ 消息模板 Bean，绑定手动创建的生产者。
     *
     * @param producer 手动创建的 RocketMQ 生产者
     * @return 已绑定生产者与字符串消息转换器的 RocketMQTemplate
     */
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