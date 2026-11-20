//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - D5 回归：默认权限码 log:deadLetter:replay → log:deadletter:replay（全小写，与迁移种子 20261115-admin-log-dlq-perm.sql 一致），补默认值兜底断言
package com.aidemo.api.log.support;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DeadLetterReplayPermissionGuard 死信重放二次校验单元测试")
class DeadLetterReplayPermissionGuardTest {

    private static final String PERM_KEY = "auth:permissions:1";

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private DeadLetterReplayPermissionGuard guard;

    @BeforeEach
    void setUp() {
        guard = new DeadLetterReplayPermissionGuard(
                stringRedisTemplate, objectMapper, DeadLetterReplayPermissionGuard.DEFAULT_REPLAY_PERM, "admin,ops-root");
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1172 移除未用参数 userId
    private void snapshot(String permCodesJson) {
        when(valueOperations.get(eq(PERM_KEY))).thenReturn(permCodesJson);
    }

    @Test
    @DisplayName("操作人在运维白名单（admin）内：直接放行，不依赖 Redis")
    void allowlistedOperatorPasses() {
        assertDoesNotThrow(() -> guard.requireReplayAllowed("1", "admin"));
        assertDoesNotThrow(() -> guard.requireReplayAllowed(null, "ops-root"));
    }

    @Test
    @DisplayName("权限快照含 log:deadletter:replay 编码：放行")
    void permissionCodeHolderPasses() {
        snapshot("{\"permCodes\":[\"log:operation:view\",\"log:deadletter:replay\"],\"apiPaths\":[]}");
        assertDoesNotThrow(() -> guard.requireReplayAllowed("1", "ordinary-user"));
    }

    @Test
    @DisplayName("D5: 默认权限码为 log:deadletter:replay（全小写，与迁移种子一致；原 camelCase 码种子中不存在）")
    void defaultPermCodeMatchesSeed() {
        assertEquals("log:deadletter:replay", DeadLetterReplayPermissionGuard.DEFAULT_REPLAY_PERM);

        // 配置为空白时回退到该默认码：持有默认码快照的操作人（非白名单）放行
        DeadLetterReplayPermissionGuard blankConfig = new DeadLetterReplayPermissionGuard(
                stringRedisTemplate, objectMapper, " ", "nobody");
        when(valueOperations.get(eq("auth:permissions:2")))
                .thenReturn("{\"permCodes\":[\"log:deadletter:replay\"]}");
        assertDoesNotThrow(() -> blankConfig.requireReplayAllowed("2", "ordinary-user"));
    }

    @Test
    @DisplayName("无身份（直连无头/伪造头被网关剥离）：403 fail-closed")
    void missingIdentityRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.requireReplayAllowed(null, null));
        assertEquals(403, ex.getCode());

        assertThrows(BusinessException.class, () -> guard.requireReplayAllowed("  ", ""));
    }

    @Test
    @DisplayName("非白名单操作人且快照缺失/无该编码：403")
    void noPermissionAndNotAllowlistedRejected() {
        snapshot(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.requireReplayAllowed("2", "ordinary-user"));
        assertEquals(403, ex.getCode());

        snapshot("{\"permCodes\":[\"log:operation:view\"]}");
        assertThrows(BusinessException.class, () -> guard.requireReplayAllowed("2", "ordinary-user"));

        // 快照 JSON 形态异常同样拒绝
        when(valueOperations.get(eq(PERM_KEY))).thenReturn("not-json");
        assertThrows(BusinessException.class, () -> guard.requireReplayAllowed("1", "ordinary-user"));
    }

    @Test
    @DisplayName("Redis 异常：拒绝（fail-closed）而非放行")
    void redisFailureFailsClosed() {
        when(valueOperations.get(eq(PERM_KEY))).thenThrow(new RuntimeException("redis down"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.requireReplayAllowed("1", "ordinary-user"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("自定义权限编码生效；空白名单配置回退默认 admin（与默认 perm 同语义）")
    void customConfigHonored() {
        DeadLetterReplayPermissionGuard custom = new DeadLetterReplayPermissionGuard(
                stringRedisTemplate, objectMapper, "log:audit:manage", "");
        // 空白名单配置回退为默认 admin 白名单 → admin 放行（不依赖 Redis）
        assertDoesNotThrow(() -> custom.requireReplayAllowed("1", "admin"));
        // 非 admin 且无自定义编码快照 → 403
        when(valueOperations.get(eq(PERM_KEY))).thenReturn("{\"permCodes\":[\"log:operation:view\"]}");
        assertThrows(BusinessException.class, () -> custom.requireReplayAllowed("1", "someone"));

        // 持有自定义编码 → 放行
        when(valueOperations.get(eq(PERM_KEY))).thenReturn("{\"permCodes\":[\"log:audit:manage\"]}");
        assertDoesNotThrow(() -> custom.requireReplayAllowed("1", "someone"));
    }
}
