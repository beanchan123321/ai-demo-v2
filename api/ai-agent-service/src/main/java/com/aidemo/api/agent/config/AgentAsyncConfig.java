package com.aidemo.api.agent.config;

import com.aidemo.api.agent.service.ChatInterruptManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Agent 编排异步执行器与分布式取消 Pub/Sub 监听配置。
 */
@Slf4j
@Configuration
@EnableScheduling
public class AgentAsyncConfig {

    @Bean(name = "agentStreamExecutor", destroyMethod = "close")
    public ExecutorService agentStreamExecutor() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("agent-stream-", 0).factory());
    }

    @Bean
    @ConditionalOnBean(RedisConnectionFactory.class)
    public RedisMessageListenerContainer agentCancelListenerContainer(RedisConnectionFactory connectionFactory,
                                                                      ChatInterruptManager interruptManager) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (message, pattern) -> {
            String body = new String(message.getBody(), StandardCharsets.UTF_8).trim();
            try {
                long runId = Long.parseLong(body);
                interruptManager.triggerLocalCancel(runId);
            } catch (NumberFormatException ex) {
                log.debug("忽略非法取消广播载荷: {}", body);
            }
        };
        container.addMessageListener(listener, new ChannelTopic(ChatInterruptManager.CANCEL_CHANNEL));
        return container;
    }
}
