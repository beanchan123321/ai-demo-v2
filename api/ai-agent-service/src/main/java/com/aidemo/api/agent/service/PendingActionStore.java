package com.aidemo.api.agent.service;

import com.aidemo.api.agent.dto.PendingAction;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 基于 Redis 的跨轮次挂起动作状态存储（Key: chat:pending:{sessionId}，TTL 5 分钟）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingActionStore {

    static final String KEY_PREFIX = "chat:pending:";
    static final Duration TTL = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public void save(String sessionId, PendingAction action) {
        if (sessionId == null || sessionId.isBlank() || action == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(action);
            redisTemplate.opsForValue().set(key(sessionId), json, TTL);
        } catch (Exception ex) {
            log.warn("写入 PendingAction 失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    public Optional<PendingAction> get(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        try {
            String raw = redisTemplate.opsForValue().get(key(sessionId));
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(raw, PendingAction.class));
        } catch (Exception ex) {
            log.warn("读取 PendingAction 失败: sessionId={}, err={}", sessionId, ex.getMessage());
            return Optional.empty();
        }
    }

    public void delete(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(key(sessionId));
        } catch (Exception ex) {
            log.warn("删除 PendingAction 失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    static String key(String sessionId) {
        return KEY_PREFIX + sessionId.trim();
    }
}
