package com.aidemo.common.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisPermissionReaderTest {

    @Test
    @DisplayName("从 Redis auth:permissions:{userId} 读取实时 permCodes 与 roleCodes")
    void readsRealtimePermissionsFromRedis() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("auth:permissions:1001")).thenReturn(
                "{\"permCodes\":[\"ontology:classes:page\",\"ontology:model:edit\"],\"roleCodes\":[\"DATA_ADMIN\"]}");

        RedisPermissionReader reader = new RedisPermissionReader(redis);
        Set<String> perms = reader.readPermissions(1001L);
        assertEquals(Set.of("ontology:classes:page", "ontology:model:edit", "DATA_ADMIN"), perms);
    }

    @Test
    @DisplayName("Redis 快照缺失或已吊销时返回空权限集合（fail-closed）")
    void returnsEmptyWhenMissingOrRevoked() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("auth:permissions:1002")).thenReturn(null);

        RedisPermissionReader reader = new RedisPermissionReader(redis);
        assertTrue(reader.readPermissions(1002L).isEmpty());
        assertTrue(new RedisPermissionReader(null).readPermissions(1002L).isEmpty());
    }
}
