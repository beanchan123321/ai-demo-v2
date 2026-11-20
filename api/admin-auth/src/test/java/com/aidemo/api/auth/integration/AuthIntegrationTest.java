package com.aidemo.api.auth.integration;

import com.aidemo.api.auth.service.AuthService;
import com.aidemo.common.util.JwtService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 认证全链路集成测试
 * 使用 Redis Testcontainer 测试 JWT → Redis权限存储 → Token验证 → 权限检查 → 黑名单 → Refresh Token
 */
// 【等保2.0 B4-3/B4-4】无 Docker 的机器上跳过而不是报错，避免本地/流水线把"环境缺失"当成"代码失败"
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("认证全链路集成测试 (Testcontainers + Redis)")
class AuthIntegrationTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void configureRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private static final String PERMISSION_PREFIX = "auth:permissions:";
    private static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";
    private static final String REFRESH_TOKEN_PREFIX = "auth:refresh:";

    @BeforeEach
    void cleanupRedis() {
        Set<String> keys = redisTemplate.keys("*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    @Test
    @DisplayName("JWT生成 → Redis权限存储 → validateToken验证 → 权限检查通过")
    void testFullAuthFlow() {
        // 1. Generate JWT
        Long userId = 1001L;
        String username = "testadmin";
        String jwt = jwtService.generateToken(userId, username);
        assertNotNull(jwt, "JWT should not be null");

        // 2. Store permissions in Redis (simulating what TokenService.createTokenWithPermissions does)
        String permJson = "{\"menuPaths\":[\"/system/user\",\"/system/role\"],"
                + "\"permCodes\":[\"user:add\",\"user:edit\"],"
                + "\"apiPaths\":[\"/api/user\",\"/api/role\"]}";
        redisTemplate.opsForValue().set(PERMISSION_PREFIX + userId, permJson, 24, TimeUnit.HOURS);

        // 3. Validate token — should return TokenInfo with full permissions
        AuthService.TokenInfo tokenInfo = authService.validateToken(jwt);
        assertNotNull(tokenInfo, "TokenInfo should not be null for valid JWT");
        assertEquals(userId, tokenInfo.getUserId());
        assertEquals(username, tokenInfo.getUsername());
        assertEquals(2, tokenInfo.getMenuPaths().size());
        assertEquals(2, tokenInfo.getPermCodes().size());
        assertEquals(2, tokenInfo.getApiPaths().size());
        assertTrue(tokenInfo.getApiPaths().contains("/api/user"));
        assertTrue(tokenInfo.getApiPaths().contains("/api/role"));

        // 4. Check permission — allowed paths
        assertTrue(authService.checkPermission(tokenInfo, "/api/user/page"));
        assertTrue(authService.checkPermission(tokenInfo, "/api/role/list"));

        // 5. Check permission — denied path
        assertFalse(authService.checkPermission(tokenInfo, "/api/menu/list"));
    }

    @Test
    @DisplayName("Token黑名单 — 退出登录后Token立即失效")
    void testTokenBlacklist() {
        Long userId = 1002L;
        String username = "blackuser";
        String jwt = jwtService.generateToken(userId, username);

        // Store permissions
        String permJson = "{\"menuPaths\":[\"/dashboard\"],\"permCodes\":[],\"apiPaths\":[\"/api/dash\"]}";
        redisTemplate.opsForValue().set(PERMISSION_PREFIX + userId, permJson, 24, TimeUnit.HOURS);

        // Token should be valid before blacklisting
        AuthService.TokenInfo before = authService.validateToken(jwt);
        assertNotNull(before, "Token should be valid before blacklisting");

        // Add to blacklist (simulating logout)
        redisTemplate.opsForValue().set(TOKEN_BLACKLIST_PREFIX + jwt, "1", 3600, TimeUnit.SECONDS);

        // Token should be invalid after blacklisting
        AuthService.TokenInfo after = authService.validateToken(jwt);
        assertNull(after, "Token should be null after blacklisting");
    }

    @Test
    @DisplayName("Refresh Token — 用Refresh Token换取新Access Token")
    void testRefreshToken() {
        Long userId = 1003L;
        String username = "refreshuser";
        String refreshToken = UUID.randomUUID().toString();

        // Store refresh token in Redis (simulating what TokenService.createRefreshToken does)
        String refreshData = "{\"userId\":" + userId + ",\"username\":\"" + username + "\"}";
        redisTemplate.opsForValue().set(REFRESH_TOKEN_PREFIX + refreshToken, refreshData, 7, TimeUnit.DAYS);

        // Store permissions
        String permJson = "{\"menuPaths\":[\"/system/user\"],\"permCodes\":[\"user:view\"],\"apiPaths\":[\"/api/user\"]}";
        redisTemplate.opsForValue().set(PERMISSION_PREFIX + userId, permJson, 24, TimeUnit.HOURS);

        // Refresh token — should return new TokenInfo with accessToken
        AuthService.TokenInfo tokenInfo = authService.refreshToken(refreshToken);
        assertNotNull(tokenInfo, "TokenInfo should not be null for valid refresh token");
        assertEquals(userId, tokenInfo.getUserId());
        assertEquals(username, tokenInfo.getUsername());
        assertNotNull(tokenInfo.getAccessToken(), "New access token should be generated");
        assertTrue(tokenInfo.getApiPaths().contains("/api/user"));

        // The new access token should be valid
        AuthService.TokenInfo validated = authService.validateToken(tokenInfo.getAccessToken());
        assertNotNull(validated, "New access token should be valid");
        assertEquals(userId, validated.getUserId());
    }

    @Test
    @DisplayName("无效Refresh Token — 返回null")
    void testInvalidRefreshToken() {
        AuthService.TokenInfo result = authService.refreshToken("non-existent-token-12345");
        assertNull(result, "Should return null for invalid refresh token");
    }

    @Test
    @DisplayName("无效JWT — validateToken返回null")
    void testInvalidJwt() {
        AuthService.TokenInfo result = authService.validateToken("invalid.jwt.token");
        assertNull(result, "Should return null for invalid JWT");
    }

    @Test
    @DisplayName("空JWT — validateToken返回null")
    void testEmptyJwt() {
        AuthService.TokenInfo result = authService.validateToken("");
        assertNull(result, "Should return null for empty JWT");
    }

    @Test
    @DisplayName("null JWT — validateToken返回null")
    void testNullJwt() {
        AuthService.TokenInfo result = authService.validateToken(null);
        assertNull(result, "Should return null for null JWT");
    }

    @Test
    @DisplayName("权限快照缺失 — 返回null 强制重新登录（等保2.0：不以空权限放行）")
    void testNoPermissionsInRedis() {
        Long userId = 1004L;
        String username = "nopermuser";
        String jwt = jwtService.generateToken(userId, username);

        // Don't store any permissions in Redis：快照缺失说明会话已失效，
        // 必须让网关回 401 触发重新登录，而不是空权限放行（前端会看到全接口 403，且绕过权限快照校验）
        AuthService.TokenInfo tokenInfo = authService.validateToken(jwt);
        assertNull(tokenInfo, "权限快照缺失时必须返回 null，由网关回 401");
    }
}
