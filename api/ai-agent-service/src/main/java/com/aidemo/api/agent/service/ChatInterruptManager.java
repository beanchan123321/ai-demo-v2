package com.aidemo.api.agent.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 聊天执行期运行态与打断补充输入队列管理器（基于 Redis）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatInterruptManager {

    static final String RUNNING_KEY_PREFIX = "chat:running:";
    static final String INTERRUPT_KEY_PREFIX = "chat:interrupt:";
    static final Duration RUNNING_TTL = Duration.ofMinutes(10);

    private final StringRedisTemplate redisTemplate;

    public void markRunning(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(runningKey(sessionId), "1", RUNNING_TTL);
        } catch (Exception ex) {
            log.warn("标记会话运行态失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    public boolean isRunning(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(runningKey(sessionId)));
        } catch (Exception ex) {
            log.warn("查询会话运行态失败: sessionId={}, err={}", sessionId, ex.getMessage());
            return false;
        }
    }

    public void clearRunning(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(runningKey(sessionId));
        } catch (Exception ex) {
            log.warn("清理会话运行态失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    public void pushSupplement(String sessionId, String text) {
        if (sessionId == null || sessionId.isBlank() || text == null || text.isBlank()) {
            return;
        }
        try {
            String key = interruptKey(sessionId);
            redisTemplate.opsForList().rightPush(key, text.trim());
            redisTemplate.expire(key, RUNNING_TTL);
        } catch (Exception ex) {
            log.warn("写入打断补充输入失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    /**
     * 原子化一次性取出并清空当前会话的补充输入队列（通过 leftPop 逐条出队避免并发丢消息）。
     */
    public List<String> drainSupplements(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return List.of();
        }
        List<String> drained = new ArrayList<>();
        try {
            String key = interruptKey(sessionId);
            String item;
            while ((item = redisTemplate.opsForList().leftPop(key)) != null) {
                if (!item.isBlank()) {
                    drained.add(item);
                }
            }
        } catch (Exception ex) {
            log.warn("读取打断补充输入队列失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
        return drained;
    }

    static String runningKey(String sessionId) {
        return RUNNING_KEY_PREFIX + sessionId.trim();
    }

    static String interruptKey(String sessionId) {
        return INTERRUPT_KEY_PREFIX + sessionId.trim();
    }
}
