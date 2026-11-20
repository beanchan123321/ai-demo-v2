//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
// 竞争重试耗尽返回 null、compare-and-delete 释放、释放异常不外抛
package com.aidemo.api.log.support;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuditChainLock 审计哈希链写锁单元测试")
class AuditChainLockTest {

    private static final String LOCK_KEY = AuditChainLock.LOCK_KEY;

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private AuditChainLock lock;

    @BeforeEach
    void setUp() {
        // 2 次重试 × 1ms 间隔：用例不等真实 10s
        lock = new AuditChainLock(redisTemplate, 2, 1L);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    @DisplayName("获取成功：SETNX 命名锁并携带覆盖最坏批次时长的租约 TTL")
    void acquireSuccessReturnsToken() {
        when(valueOperations.setIfAbsent(eq(LOCK_KEY), anyString(), any(Duration.class))).thenReturn(true);

        String token = lock.acquire();

        assertNotNull(token);
        verify(valueOperations).setIfAbsent(eq(LOCK_KEY), anyString(), eq(AuditChainLock.LEASE_TTL));
    }

    @Test
    @DisplayName("Redis 异常：抛 BusinessException 中止本轮写入（fail-closed，绝不降级放行）")
    void acquireRedisFailureFailsClosed() {
        when(valueOperations.setIfAbsent(eq(LOCK_KEY), anyString(), any(Duration.class)))
                .thenThrow(new IllegalStateException("redis connection refused"));

        BusinessException ex = assertThrows(BusinessException.class, lock::acquire);
        assertTrue(ex.getMessage().contains("Redis"), "异常应说明 Redis 写锁不可用: " + ex.getMessage());
    }

    @Test
    @DisplayName("锁被持续占用：重试耗尽返回 null（调用方按写入繁忙处理）")
    void acquireContentionExhaustedReturnsNull() {
        when(valueOperations.setIfAbsent(eq(LOCK_KEY), anyString(), any(Duration.class))).thenReturn(false);

        assertNull(lock.acquire());
    }

    @Test
    @DisplayName("竞争后获取成功：重试期间不放弃，第二次 SETNX 成功返回 token")
    void acquireRetryThenSuccess() {
        when(valueOperations.setIfAbsent(eq(LOCK_KEY), anyString(), any(Duration.class)))
                .thenReturn(false)
                .thenReturn(true);

        assertNotNull(lock.acquire());
    }

    @Test
    @DisplayName("释放：按 token compare-and-delete")
    void releaseDeletesWithToken() {
        lock.release("token-1");

        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of(LOCK_KEY)), eq("token-1"));
    }

    @Test
    @DisplayName("释放异常不外抛（锁随租约过期自愈）")
    void releaseFailureSwallowed() {
        when(redisTemplate.execute(any(RedisScript.class), any(List.class), anyString()))
                .thenThrow(new IllegalStateException("redis down"));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> lock.release("token-1"));
    }

    @Test
    @DisplayName("null token 直接跳过释放（未取到锁无需释放）")
    void releaseNullTokenNoop() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> lock.release(null));
        verify(redisTemplate, org.mockito.Mockito.never())
                .execute(any(RedisScript.class), any(List.class), anyString());
    }
}
