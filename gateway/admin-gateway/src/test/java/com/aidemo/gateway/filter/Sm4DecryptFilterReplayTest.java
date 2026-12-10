package com.aidemo.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class Sm4DecryptFilterReplayTest {

    @Test
    void shouldRejectExpiredTimestampAndDuplicateNonce() {
        Sm4DecryptFilter filter = new Sm4DecryptFilter(null);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true)
                .thenReturn(false);
        filter.setRedisTemplate(redis);

        // 有效时间戳 + 首次 Nonce -> 放行
        MockServerHttpRequest validReq = MockServerHttpRequest.post("/api/agent/runs/stream")
                .header("X-Request-Timestamp", String.valueOf(System.currentTimeMillis()))
                .header("X-Request-Nonce", "nonce-fresh")
                .build();
        assertTrue(filter.validateReplayHeaders(validReq));

        // 过期时间戳 -> 拒绝
        long expiredTs = System.currentTimeMillis() - 600_000L;
        MockServerHttpRequest expiredReq = MockServerHttpRequest.post("/api/agent/runs/stream")
                .header("X-Request-Timestamp", String.valueOf(expiredTs))
                .header("X-Request-Nonce", "nonce-expired")
                .build();
        assertFalse(filter.validateReplayHeaders(expiredReq));

        // 重复 Nonce -> 拒绝
        MockServerHttpRequest replayReq = MockServerHttpRequest.post("/api/agent/runs/stream")
                .header("X-Request-Timestamp", String.valueOf(System.currentTimeMillis()))
                .header("X-Request-Nonce", "nonce-fresh")
                .build();
        assertFalse(filter.validateReplayHeaders(replayReq));
    }
}
