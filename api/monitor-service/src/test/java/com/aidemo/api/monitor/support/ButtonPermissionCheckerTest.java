//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ButtonPermissionChecker 单测：有码通过/无码拒绝/快照缺失拒绝/
//  Redis 异常拒绝/坏报文拒绝/身份头缺失与非法拒绝（fail-closed 全路径覆盖）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰（@DisplayName 不变，语义覆盖不变）
package com.aidemo.api.monitor.support;

import com.aidemo.common.exception.BusinessException;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * ButtonPermissionChecker 单元测试（mock Redis，不依赖外部环境）
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ButtonPermissionChecker 按钮权限二次校验单元测试")
class ButtonPermissionCheckerTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private ButtonPermissionChecker checker;

    @BeforeEach
    void setUp() {
        checker = new ButtonPermissionChecker(stringRedisTemplate, new ObjectMapper());
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    private void snapshot(String json) {
        when(valueOperations.get("auth:permissions:" + 10001L)).thenReturn(json);
    }

    @Test
    @DisplayName("快照含目标编码 → hasPermissionCode=true")
    void hasPermissionCodeHit() {
        snapshot("{\"permCodes\":[\"monitor:rule:view\",\"monitor:rule:delete\"],\"apiPaths\":[]}");
        assertTrue(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("快照不含目标编码 → false")
    void hasPermissionCodeMiss() {
        snapshot("{\"permCodes\":[\"monitor:rule:view\"]}");
        assertFalse(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("快照缺失（未登录/过期）→ false（fail-closed）")
    void hasPermissionCodeSnapshotMissing() {
        when(valueOperations.get(anyString())).thenReturn(null);
        assertFalse(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("Redis 异常 → false（fail-closed）")
    void hasPermissionCodeRedisError() {
        when(valueOperations.get(anyString())).thenThrow(new IllegalStateException("redis down"));
        assertFalse(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("快照为坏 JSON → false（fail-closed）")
    void hasPermissionCodeBadJson() {
        snapshot("not-a-json{{{");
        assertFalse(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("permCodes 非数组 → false")
    void hasPermissionCodePermCodesNotArray() {
        snapshot("{\"permCodes\":\"monitor:rule:delete\"}");
        assertFalse(checker.hasPermissionCode(10001L, "monitor:rule:delete"));
    }

    @Test
    @DisplayName("入参非法（operatorId/permCode 为空）→ false")
    void hasPermissionCodeInvalidArgs() {
        assertFalse(checker.hasPermissionCode(null, "monitor:rule:delete"));
        assertFalse(checker.hasPermissionCode(10001L, ""));
        assertFalse(checker.hasPermissionCode(10001L, null));
    }

    @Test
    @DisplayName("require：持有编码 → 放行")
    void requirePass() {
        snapshot("{\"permCodes\":[\"monitor:channel:view\"]}");
        assertDoesNotThrow(() -> checker.require("10001", "monitor:channel:view"));
    }

    @Test
    @DisplayName("require：无编码 → 403 BusinessException")
    void requireDenied() {
        snapshot("{\"permCodes\":[]}");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> checker.require("10001", "monitor:channel:delete"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("require：快照缺失 → 403")
    void requireSnapshotMissing() {
        when(valueOperations.get(anyString())).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> checker.require("10001", "monitor:history:view"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("require：身份头缺失/非法 → 403")
    void requireBadIdentityHeader() {
        BusinessException missing = assertThrows(BusinessException.class,
                () -> checker.require(null, "monitor:alert-event:delete"));
        assertEquals(403, missing.getCode());

        BusinessException notNumber = assertThrows(BusinessException.class,
                () -> checker.require("abc", "monitor:alert-event:delete"));
        assertEquals(403, notNumber.getCode());
    }
}
