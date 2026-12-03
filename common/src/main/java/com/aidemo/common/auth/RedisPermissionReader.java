package com.aidemo.common.auth;

import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 共享 Redis 实时权限快照读取器（auth:permissions:{userId}）。
 * 淘汰对客户端/转发头 X-Acl-Roles 的信任，Redis 缺失或已吊销时返回空集合（fail-closed）。
 */
@Slf4j
public class RedisPermissionReader {

    public static final String PERMISSION_KEY_PREFIX = "auth:permissions:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    public RedisPermissionReader(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 读取指定用户的实时权限码与角色集合；Redis 不可用或键不存在时返回空集合。
     */
    public Set<String> readPermissions(Long userId) {
        if (userId == null || userId <= 0 || redisTemplate == null) {
            return Collections.emptySet();
        }
        try {
            String raw = redisTemplate.opsForValue().get(PERMISSION_KEY_PREFIX + userId);
            if (raw == null || raw.isBlank()) {
                return Collections.emptySet();
            }
            Map<String, Object> snapshot = objectMapper.readValue(raw, new TypeReference<>() {});
            Set<String> perms = new LinkedHashSet<>();
            collectStrings(perms, snapshot.get("permCodes"));
            collectStrings(perms, snapshot.get("roleCodes"));
            collectStrings(perms, snapshot.get("roles"));
            return perms.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(perms);
        } catch (Exception e) {
            log.warn("读取用户 Redis 实时权限快照失败（按空权限处理）: userId={}, err={}", userId, e.getMessage());
            return Collections.emptySet();
        }
    }

    private static void collectStrings(Set<String> target, Object rawList) {
        if (!(rawList instanceof Collection<?> list)) {
            return;
        }
        for (Object item : list) {
            if (item != null) {
                String text = String.valueOf(item).trim();
                if (!text.isEmpty()) {
                    target.add(text);
                }
            }
        }
    }
}
