//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysPermission;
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
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * TokenService 单元测试
 * <p>覆盖：
 * <ul>
 *   <li>createTokenWithPermissions：JWT生成 + 权限查询 + Redis存储</li>
 *   <li>无权限用户处理</li>
 *   <li>Redis存储失败容错</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private JwtService jwtService;
    @Mock private SysMenuMapper sysMenuMapper;
    @Mock private SysPermissionMapper sysPermissionMapper;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private SetOperations<String, String> setOperations;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        // ObjectMapper 已改为构造器注入（复用 JacksonWebConfig 的 bean），测试直接 new
        tokenService = new TokenService(redisTemplate, jwtService, JsonMapperFactory.create(),
                sysMenuMapper, sysPermissionMapper, new SecurityProperties(),
                new com.aidemo.api.admin.config.AdminSecurityProperties());
        // createRefreshToken 维护 auth:refresh-ids:{userId} 反向索引（Set），lenient 避免未用例报错
        lenient().when(redisTemplate.opsForSet()).thenReturn(setOperations);
        lenient().when(setOperations.add(anyString(), anyString())).thenReturn(1L);
        lenient().when(redisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
    }

    @Test
    @DisplayName("createTokenWithPermissions(SysUser) 正常流程：生成JWT+查询权限+存Redis")
    void shouldCreateTokenWithFullPermissions() {
        SysUser user = new SysUser();
        user.setId(1L);
        user.setUsername("admin");

        when(jwtService.generateToken(1L, "admin")).thenReturn("mock.jwt.token");
        when(sysMenuMapper.selectPathsByUserId(1L))
                .thenReturn(List.of("/system/user", "/system/role", "/knowledge/list"));

        SysPermission perm1 = new SysPermission();
        perm1.setPermCode("user:add");
        perm1.setApiPath("/api/user");

        SysPermission perm2 = new SysPermission();
        perm2.setPermCode("user:edit");
        perm2.setApiPath("/api/user");

        SysPermission perm3 = new SysPermission();
        perm3.setPermCode("role:list");
        perm3.setApiPath("/api/role");

        when(sysPermissionMapper.selectByUserId(1L)).thenReturn(List.of(perm1, perm2, perm3));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        TokenService.PermissionResult result = tokenService.createTokenWithPermissions(user);

        assertNotNull(result);
        assertEquals("mock.jwt.token", result.getToken());
        // permCodes: user:add, user:edit, role:list (去重后)
        assertEquals(3, result.getPermCodes().size());
        assertTrue(result.getPermCodes().contains("user:add"));
        // apiPaths: /api/user, /api/role (去重后)
        assertEquals(2, result.getApiPaths().size());
        assertTrue(result.getApiPaths().contains("/api/user"));
        assertTrue(result.getApiPaths().contains("/api/role"));
        assertEquals(3, result.getMenuPaths().size());

        // 权限快照 TTL 与 Refresh Token 7 天对齐（原 24h）
        verify(valueOperations).set(eq("auth:permissions:1"), anyString(), eq(7L), eq(TimeUnit.DAYS));
    }

    @Test
    @DisplayName("createTokenWithPermissions(userId, username) 用户无权限 → 返回空列表")
    void shouldCreateTokenWithEmptyPermissions() {
        when(jwtService.generateToken(99L, "newuser")).thenReturn("empty.jwt.token");
        when(sysMenuMapper.selectPathsByUserId(99L)).thenReturn(Collections.emptyList());
        when(sysPermissionMapper.selectByUserId(99L)).thenReturn(Collections.emptyList());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        TokenService.PermissionResult result =
                tokenService.createTokenWithPermissions(99L, "newuser");

        assertNotNull(result);
        assertEquals("empty.jwt.token", result.getToken());
        assertTrue(result.getPermCodes().isEmpty());
        assertTrue(result.getApiPaths().isEmpty());
        assertTrue(result.getMenuPaths().isEmpty());
    }

    @Test
    @DisplayName("权限查询返回null → 视为空列表不报错")
    void shouldHandleNullPermissionQueryResult() {
        when(jwtService.generateToken(50L, "testuser")).thenReturn("null.perm.jwt");
        when(sysMenuMapper.selectPathsByUserId(50L)).thenReturn(null);
        when(sysPermissionMapper.selectByUserId(50L)).thenReturn(null);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        TokenService.PermissionResult result =
                tokenService.createTokenWithPermissions(50L, "testuser");

        assertNotNull(result);
        assertTrue(result.getMenuPaths().isEmpty());
        assertTrue(result.getPermCodes().isEmpty());
        assertTrue(result.getApiPaths().isEmpty());
    }

    @Test
    @DisplayName("含null permCode/apiPath的权限 → 被过滤掉")
    void shouldFilterNullPermCodeAndApiPath() {
        when(jwtService.generateToken(10L, "admin2")).thenReturn("filter.jwt");
        when(sysMenuMapper.selectPathsByUserId(10L)).thenReturn(List.of("/dashboard"));

        SysPermission permWithNullCode = new SysPermission();
        permWithNullCode.setPermCode(null);
        permWithNullCode.setApiPath("/api/dash");

        SysPermission permWithEmptyPath = new SysPermission();
        permWithEmptyPath.setPermCode("dash:view");
        permWithEmptyPath.setApiPath("");

        SysPermission validPerm = new SysPermission();
        validPerm.setPermCode("dash:edit");
        validPerm.setApiPath("/api/dash");

        when(sysPermissionMapper.selectByUserId(10L))
                .thenReturn(List.of(permWithNullCode, permWithEmptyPath, validPerm));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        TokenService.PermissionResult result =
                tokenService.createTokenWithPermissions(10L, "admin2");

        // permCodes: dash:view、dash:edit（仅null被过滤）
        assertEquals(2, result.getPermCodes().size());
        assertTrue(result.getPermCodes().containsAll(List.of("dash:view", "dash:edit")));
        // apiPaths: /api/dash (空字符串被过滤, 重复的去重)
        assertEquals(1, result.getApiPaths().size());
        assertTrue(result.getApiPaths().contains("/api/dash"));
    }

    @Test
    @DisplayName("Redis存储失败 → 不抛异常, 正常返回结果")
    void shouldNotThrowWhenRedisFails() {
        when(jwtService.generateToken(5L, "failuser")).thenReturn("redis.fail.jwt");
        when(sysMenuMapper.selectPathsByUserId(5L)).thenReturn(Collections.emptyList());
        when(sysPermissionMapper.selectByUserId(5L)).thenReturn(Collections.emptyList());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new RuntimeException("Redis连接失败"))
                .when(valueOperations).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));

        // storePermissions内部catch了异常，不应抛出
        TokenService.PermissionResult result =
                tokenService.createTokenWithPermissions(5L, "failuser");

        assertNotNull(result);
        assertEquals("redis.fail.jwt", result.getToken());
    }
}
