package com.aidemo.api.agent.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 聊天执行期运行态与打断补充输入队列管理器（基于 Redis）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatInterruptManager {

    static final String RUNNING_KEY_PREFIX = "chat:running:";
    static final String LOCK_KEY_PREFIX = "chat:lock:";
    static final String CLIENT_REQ_KEY_PREFIX = "chat:req:";
    static final String INTERRUPT_KEY_PREFIX = "chat:interrupt:";
    static final String CANCEL_KEY_PREFIX = "chat:cancel:";
    static final String EVENTS_KEY_PREFIX = "chat:events:";
    public static final String CANCEL_CHANNEL = "chat:cancel:channel";
    static final Duration RUNNING_TTL = Duration.ofMinutes(10);
    static final Duration CLIENT_REQ_TTL = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;
    private final Map<Long, AtomicBoolean> localCancelFlags = new ConcurrentHashMap<>();

    public boolean tryAcquireSessionLock(String sessionId, String ownerToken, Duration ttl) {
        if (sessionId == null || sessionId.isBlank() || ownerToken == null || ownerToken.isBlank()) {
            return true;
        }
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                    lockKey(sessionId), ownerToken, ttl != null ? ttl : Duration.ofSeconds(30));
            return !Boolean.FALSE.equals(acquired);
        } catch (Exception ex) {
            log.warn("获取会话分布式锁失败（降级放行）: sessionId={}, err={}", sessionId, ex.getMessage());
            return true;
        }
    }

    public void releaseSessionLock(String sessionId, String ownerToken) {
        if (sessionId == null || sessionId.isBlank() || ownerToken == null || ownerToken.isBlank()) {
            return;
        }
        try {
            String key = lockKey(sessionId);
            String current = redisTemplate.opsForValue().get(key);
            if (ownerToken.equals(current)) {
                redisTemplate.delete(key);
            }
        } catch (Exception ex) {
            log.warn("释放会话分布式锁失败: sessionId={}, err={}", sessionId, ex.getMessage());
        }
    }

    public boolean tryClaimClientRequest(long tenantId, long userId, String clientRequestId) {
        if (clientRequestId == null || clientRequestId.isBlank()) {
            return true;
        }
        try {
            Boolean claimed = redisTemplate.opsForValue().setIfAbsent(
                    clientReqKey(tenantId, userId, clientRequestId), "1", CLIENT_REQ_TTL);
            return !Boolean.FALSE.equals(claimed);
        } catch (Exception ex) {
            log.warn("校验 clientRequestId 幂等失败（降级放行）: clientRequestId={}, err={}", clientRequestId, ex.getMessage());
            return true;
        }
    }

    public void registerLocalCancelFlag(long runId, AtomicBoolean flag) {
        if (flag != null) {
            localCancelFlags.put(runId, flag);
        }
    }

    public void unregisterLocalCancelFlag(long runId) {
        localCancelFlags.remove(runId);
    }

    public void triggerLocalCancel(long runId) {
        AtomicBoolean flag = localCancelFlags.get(runId);
        if (flag != null) {
            flag.set(true);
        }
    }

    public void markCancelled(long runId) {
        triggerLocalCancel(runId);
        try {
            redisTemplate.opsForValue().set(cancelKey(runId), "1", RUNNING_TTL);
            redisTemplate.convertAndSend(CANCEL_CHANNEL, String.valueOf(runId));
        } catch (Exception ex) {
            log.warn("写入分布式取消信号失败: runId={}, err={}", runId, ex.getMessage());
        }
    }

    public boolean isCancelled(long runId) {
        AtomicBoolean local = localCancelFlags.get(runId);
        if (local != null && local.get()) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(cancelKey(runId)));
        } catch (Exception ex) {
            log.warn("查询分布式取消信号失败: runId={}, err={}", runId, ex.getMessage());
            return false;
        }
    }

    public void clearCancelled(long runId) {
        localCancelFlags.remove(runId);
        try {
            redisTemplate.delete(cancelKey(runId));
        } catch (Exception ex) {
            log.warn("清理分布式取消信号失败: runId={}, err={}", runId, ex.getMessage());
        }
    }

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

    static String lockKey(String sessionId) {
        return LOCK_KEY_PREFIX + sessionId.trim();
    }

    static String clientReqKey(long tenantId, long userId, String clientRequestId) {
        return CLIENT_REQ_KEY_PREFIX + tenantId + ":" + userId + ":" + clientRequestId.trim();
    }

    public record RecordedSseEvent(long id, String event, String dataJson) {}

    public long recordStreamEvent(long runId, String eventName, String dataJson) {
        if (runId <= 0 || eventName == null) {
            return 0L;
        }
        try {
            String key = eventsKey(runId);
            Long size = redisTemplate.opsForList().rightPush(key, eventName + "\n" + (dataJson == null ? "{}" : dataJson));
            redisTemplate.expire(key, RUNNING_TTL);
            return size != null ? size : 0L;
        } catch (Exception ex) {
            log.debug("记录 SSE 事件失败: runId={}, err={}", runId, ex.getMessage());
            return 0L;
        }
    }

    public List<RecordedSseEvent> listEventsAfter(long runId, String lastEventId) {
        if (runId <= 0 || lastEventId == null || lastEventId.isBlank()) {
            return List.of();
        }
        long afterId;
        try {
            afterId = Long.parseLong(lastEventId.trim());
        } catch (NumberFormatException ex) {
            return List.of();
        }
        try {
            List<String> raw = redisTemplate.opsForList().range(eventsKey(runId), Math.max(0L, afterId), -1);
            if (raw == null || raw.isEmpty()) {
                return List.of();
            }
            List<RecordedSseEvent> out = new ArrayList<>(raw.size());
            long seq = Math.max(0L, afterId);
            for (String item : raw) {
                seq++;
                int nl = item.indexOf('\n');
                if (nl > 0) {
                    out.add(new RecordedSseEvent(seq, item.substring(0, nl), item.substring(nl + 1)));
                }
            }
            return out;
        } catch (Exception ex) {
            log.debug("读取增量 SSE 事件失败: runId={}, err={}", runId, ex.getMessage());
            return List.of();
        }
    }

    static String eventsKey(long runId) {
        return EVENTS_KEY_PREFIX + runId;
    }

    static String cancelKey(long runId) {
        return CANCEL_KEY_PREFIX + runId;
    }
}
