//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.util.JwtService;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 【SEC-014】TokenService 并发会话上限（ZSet 会话注册 + 裁剪）单元测试。
 */
@ExtendWith(MockitoExtension.class)
class TokenServiceSessionLimitTest {

    private static final String REGISTRY_KEY = "session:reg:1";

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private JwtService jwtService;
    @Mock private SysMenuMapper sysMenuMapper;
    @Mock private SysPermissionMapper sysPermissionMapper;
    @Mock private ZSetOperations<String, String> zSetOperations;

    private AdminSecurityProperties adminSecurityProperties;

    private TokenService newService() {
        return new TokenService(redisTemplate, jwtService, JsonMapperFactory.create(),
                sysMenuMapper, sysPermissionMapper, new SecurityProperties(), adminSecurityProperties);
    }

    private SysUser adminUser() {
        SysUser user = new SysUser();
        user.setId(1L);
        user.setUsername("admin");
        return user;
    }

    @BeforeEach
    void setUp() {
        adminSecurityProperties = new AdminSecurityProperties();
        lenient().when(jwtService.generateToken(1L, "admin")).thenReturn("mock.jwt.token");
        lenient().when(sysMenuMapper.selectPathsByUserId(1L)).thenReturn(Collections.emptyList());
        lenient().when(sysPermissionMapper.selectByUserId(1L)).thenReturn(Collections.emptyList());
        lenient().when(redisTemplate.opsForValue()).thenReturn(null); // storePermissions 容错路径不依赖
        // storePermissions 会捕获 null ops 异常，无需真实值；为避免 NPE 走 catch，保持 null 即可
    }

    @Test
    @DisplayName("max-sessions=2 且已有 3 个会话 → 注册本次并裁剪最旧 1 个（吊销其 Refresh Token）")
    void shouldTrimOldestSessionWhenOverLimit() {
        adminSecurityProperties.setMaxSessionsPerUser(2);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOperations);
        lenient().when(zSetOperations.add(eq(REGISTRY_KEY), anyString(), anyDouble())).thenReturn(true);
        when(zSetOperations.zCard(REGISTRY_KEY)).thenReturn(3L);
        Set<String> oldest = new LinkedHashSet<>(List.of("old-session-token"));
        when(zSetOperations.range(REGISTRY_KEY, 0, 0)).thenReturn(oldest);

        TokenService.PermissionResult result = newService().createTokenWithPermissions(adminUser());

        assertNotNull(result);
        verify(zSetOperations).add(eq(REGISTRY_KEY), anyString(), anyDouble());
        verify(redisTemplate).expire(REGISTRY_KEY, 8L, TimeUnit.DAYS);
        // 被裁剪会话的 Refresh Token 吊销（复用现有键删除能力）
        verify(redisTemplate).delete(List.of("auth:refresh:old-session-token"));
        verify(zSetOperations).remove(REGISTRY_KEY, oldest.toArray());
    }

    @Test
    @DisplayName("会话数未超限 → 只注册不裁剪")
    void shouldOnlyRegisterWhenUnderLimit() {
        adminSecurityProperties.setMaxSessionsPerUser(5);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOperations);
        lenient().when(zSetOperations.add(eq(REGISTRY_KEY), anyString(), anyDouble())).thenReturn(true);
        when(zSetOperations.zCard(REGISTRY_KEY)).thenReturn(2L);

        newService().createTokenWithPermissions(adminUser());

        verify(zSetOperations).add(eq(REGISTRY_KEY), anyString(), anyDouble());
        verify(zSetOperations, never()).range(anyString(), anyLong(), anyLong());
        verify(redisTemplate, never()).delete(any(java.util.Collection.class));
    }

    @Test
    @DisplayName("默认 max-sessions=0（不限制）→ 不触碰 ZSet，保持现状零开销")
    void shouldSkipWhenUnlimited() {
        assertEquals(0, adminSecurityProperties.getMaxSessionsPerUser());

        newService().createTokenWithPermissions(adminUser());

        verifyNoInteractions(zSetOperations);
    }

    @Test
    @DisplayName("Redis 异常 → 只记日志不阻断登录（token 正常签发）")
    void shouldNotBreakLoginWhenRedisFails() {
        adminSecurityProperties.setMaxSessionsPerUser(2);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(zSetOperations.add(eq(REGISTRY_KEY), anyString(), anyDouble()))
                .thenThrow(new IllegalStateException("redis down"));

        TokenService.PermissionResult result = newService().createTokenWithPermissions(adminUser());

        assertNotNull(result);
        assertEquals("mock.jwt.token", result.getToken());
    }
}
