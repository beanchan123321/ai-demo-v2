//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
package com.aidemo.api.auth.service;

import com.aidemo.common.util.JwtService;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AuthService 单元测试
 * <p>覆盖：
 * <ul>
 *   <li>validateToken：JWT验证 + Redis权限查询 + 过期刷新</li>
 *   <li>checkPermission：API路径权限 + 菜单路径权限 + 无权限拒绝</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private JwtService jwtService;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private Claims mockClaims;

    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(redisTemplate, jwtService, objectMapper);
    }

    // ─────────────────────────────────────────────────────────────
    //  validateToken 测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("validateToken 测试")
    class ValidateTokenTests {

        @Test
        @DisplayName("null JWT 返回 null")
        void shouldReturnNullForNullJwt() {
            assertNull(authService.validateToken(null));
        }

        @Test
        @DisplayName("空字符串 JWT 返回 null")
        void shouldReturnNullForEmptyJwt() {
            assertNull(authService.validateToken(""));
        }

        @Test
        @DisplayName("JWT签名验证失败返回 null")
        void shouldReturnNullWhenJwtValidationFails() {
            String jwt = "invalid.token.here";
            when(jwtService.validateToken(jwt)).thenReturn(null);

            assertNull(authService.validateToken(jwt));
            verify(jwtService).validateToken(jwt);
        }

        @Test
        @DisplayName("JWT缺少userId返回 null")
        void shouldReturnNullWhenUserIdMissing() {
            String jwt = "valid.token";
            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(null);
            when(jwtService.getUsername(mockClaims)).thenReturn("admin");

            assertNull(authService.validateToken(jwt));
        }

        @Test
        @DisplayName("JWT缺少username返回 null")
        void shouldReturnNullWhenUsernameMissing() {
            String jwt = "valid.token";
            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(1L);
            when(jwtService.getUsername(mockClaims)).thenReturn(null);

            assertNull(authService.validateToken(jwt));
        }

        @Test
        @DisplayName("有效JWT + Redis有新格式权限数据 → 返回TokenInfo")
        void shouldReturnTokenInfoWithNewFormatPermissions() {
            String jwt = "valid.jwt.token";

            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(100L);
            when(jwtService.getUsername(mockClaims)).thenReturn("admin");

            String permJson = "{\"menuPaths\":[\"/system/user\",\"/system/role\"],"
                    + "\"permCodes\":[\"user:add\",\"user:edit\"],"
                    + "\"apiPaths\":[\"/api/user\",\"/api/role\"]}";

            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("auth:permissions:100")).thenReturn(permJson);
            when(redisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

            AuthService.TokenInfo tokenInfo = authService.validateToken(jwt);

            assertNotNull(tokenInfo);
            assertEquals(100L, tokenInfo.getUserId());
            assertEquals("admin", tokenInfo.getUsername());
            assertEquals(2, tokenInfo.getMenuPaths().size());
            assertEquals(2, tokenInfo.getPermCodes().size());
            assertEquals(2, tokenInfo.getApiPaths().size());
            assertTrue(tokenInfo.getApiPaths().contains("/api/user"));

            verify(redisTemplate).expire("auth:permissions:100", 7 * 24, TimeUnit.HOURS);
        }

        @Test
        @DisplayName("有效JWT + Redis有旧格式权限数据(纯列表) → 返回TokenInfo")
        void shouldReturnTokenInfoWithOldFormatPermissions() {
            String jwt = "valid.jwt.token";

            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(200L);
            when(jwtService.getUsername(mockClaims)).thenReturn("user1");

            String permJson = "[\"/system/user\",\"/knowledge/list\"]";

            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("auth:permissions:200")).thenReturn(permJson);
            when(redisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

            AuthService.TokenInfo tokenInfo = authService.validateToken(jwt);

            assertNotNull(tokenInfo);
            assertEquals(200L, tokenInfo.getUserId());
            assertEquals(2, tokenInfo.getMenuPaths().size());
            assertTrue(tokenInfo.getPermCodes().isEmpty());
            assertTrue(tokenInfo.getApiPaths().isEmpty());
        }

        @Test
        @DisplayName("有效JWT + Redis无权限数据 → 返回null（由调用方触发重新登录）")
        void shouldReturnTokenInfoWithEmptyPermissionsWhenRedisEmpty() {
            String jwt = "valid.jwt.token";

            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(300L);
            when(jwtService.getUsername(mockClaims)).thenReturn("user2");
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("auth:permissions:300")).thenReturn(null);

            assertNull(authService.validateToken(jwt));
        }

        @Test
        @DisplayName("有效JWT + Redis权限JSON损坏 → 返回null（由调用方触发重新登录）")
        void shouldReturnTokenInfoWithEmptyPermissionsWhenJsonCorrupt() {
            String jwt = "valid.jwt.token";

            when(jwtService.validateToken(jwt)).thenReturn(mockClaims);
            when(jwtService.getUserId(mockClaims)).thenReturn(400L);
            when(jwtService.getUsername(mockClaims)).thenReturn("user3");
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("auth:permissions:400")).thenReturn("{invalid json!!!");

            assertNull(authService.validateToken(jwt));
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  checkPermission 测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("checkPermission 测试")
    class CheckPermissionTests {

        @Test
        @DisplayName("null TokenInfo → 拒绝访问")
        void shouldDenyWhenTokenInfoNull() {
            assertFalse(authService.checkPermission(null, "/api/user/page"));
        }

        @Test
        @DisplayName("API路径精确匹配 → 允许访问")
        void shouldAllowWhenApiPathExactMatch() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of(), List.of(),
                    List.of("/api/user", "/api/role"));

            assertTrue(authService.checkPermission(info, "/api/user"));
        }

        @Test
        @DisplayName("API路径前缀匹配(/api/user/page) → 允许访问")
        void shouldAllowWhenApiPathPrefixMatch() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of(), List.of(),
                    List.of("/api/user"));

            assertTrue(authService.checkPermission(info, "/api/user/page"));
        }

        @Test
        @DisplayName("API路径不应误匹配(/api/user-group vs /api/user)")
        void shouldNotMismatchSimilarPaths() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of(), List.of(),
                    List.of("/api/user"));

            assertFalse(authService.checkPermission(info, "/api/user-group"));
        }

        @Test
        @DisplayName("菜单路径不再隐含接口授权 → 默认拒绝（等保2.0 B2-A4）")
        void shouldDenyWhenOnlyMenuPathMatches() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of("/system/user", "/system/role"), List.of(),
                    List.of());

            // 有菜单 /system/user 但没有 api_path 登记：默认拒绝，避免"有菜单即可访问模块下任意接口"的垂直越权
            assertFalse(authService.checkPermission(info, "/api/user/page"));
        }

        @Test
        @DisplayName("菜单兜底按模块段匹配，且迁移期开关打开时才放行")
        void shouldAllowMenuFallbackOnlyWhenExplicitlyEnabled() {
            // 模块级语义：接口 /api/user/... 对应菜单 /user/...
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of("/user/list"), List.of(),
                    List.of());

            org.springframework.test.util.ReflectionTestUtils.setField(authService, "menuFallbackEnabled", true);
            try {
                assertTrue(authService.checkPermission(info, "/api/user/page"));
            } finally {
                org.springframework.test.util.ReflectionTestUtils.setField(authService, "menuFallbackEnabled", false);
            }
            // 开关关闭后同样数据必须拒绝
            assertFalse(authService.checkPermission(info, "/api/user/page"));
        }

        @Test
        @DisplayName("无任何匹配权限 → 拒绝访问")
        void shouldDenyWhenNoPermissionMatch() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of("/knowledge/list"), List.of(),
                    List.of("/api/knowledge"));

            assertFalse(authService.checkPermission(info, "/api/user/page"));
        }

        @Test
        @DisplayName("已登录用户可调用授权看板端点，普通未授权详情仍拒绝")
        void shouldAllowAuthenticatedPublishedPanelEndpointsWithoutMenuPermission() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    7L, "viewer", List.of(), List.of(), List.of());

            assertTrue(authService.checkPermission(info, "/api/bi/panel/my-published"));
            assertTrue(authService.checkPermission(info, "/api/bi/panel/published/123"));
            assertFalse(authService.checkPermission(info, "/api/bi/panel/get/123"));
        }

        @Test
        @DisplayName("非/api/路径 → 拒绝访问(菜单路径回退无效)")
        void shouldDenyNonApiPath() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of("/system/user"), List.of(),
                    List.of());

            assertFalse(authService.checkPermission(info, "/other/path"));
        }

        @Test
        @DisplayName("空apiPaths + 空menuPaths → 拒绝访问")
        void shouldDenyWhenBothPathsEmpty() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    1L, "admin",
                    List.of(), List.of(),
                    List.of());

            assertFalse(authService.checkPermission(info, "/api/user/page"));
        }

        @Test
        @DisplayName("登录用户可自助访问个人信息接口（无 user:* 权限也不 403），其它用户管理接口仍拒绝")
        void shouldAllowSelfProfileEndpointsForAnyLoggedInUser() {
            // 业务员/审计员类角色没有任何 apiPaths，个人信息弹窗仍必须能查、能验密、能保存
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    9L, "viewer",
                    List.of(), List.of(),
                    List.of());

            assertTrue(authService.checkPermission(info, "/api/admin/user/profile/current"));
            assertTrue(authService.checkPermission(info, "/api/admin/user/profile/verify-password"));
            assertTrue(authService.checkPermission(info, "/api/admin/user/profile"));
            // 自助放行只覆盖 /profile 前缀，管理端用户接口仍按 api_path 授权
            assertFalse(authService.checkPermission(info, "/api/admin/user/page"));
        }

        @Test
        @DisplayName("强制改密用户仍不能走个人信息接口（仅放行改密/登出/本人菜单）")
        void shouldDenySelfProfileWhenMustChangePwd() {
            AuthService.TokenInfo info = new AuthService.TokenInfo(
                    9L, "viewer",
                    List.of(), List.of(), List.of(), (String) null, true); //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 TokenPair 重载消歧

            assertFalse(authService.checkPermission(info, "/api/admin/user/profile/current"));
            assertTrue(authService.checkPermission(info, "/api/admin/user/password"));
        }
    }
}
