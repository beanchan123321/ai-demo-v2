//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-005c DatasourceAccessGuard 单测：创建者本人放行、权限快照含管理码放行、
// 快照缺失/无码/Redis异常/身份缺失 一律 403（fail-closed）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1450：guard 字段改为各用例局部变量（newGuard() 工厂）
package com.aidemo.api.warehouse.support;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DatasourceAccessGuard - 数据源写操作归属校验（SEC-005c）")
class DatasourceAccessGuardTest {

    private static final String DEFAULT_PERM = "warehouse:datasource:manage";
    private static final String SNAPSHOT_KEY = "auth:permissions:42";

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    @BeforeEach
    void setUp() {
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    private DatasourceAccessGuard newGuard() {
        return new DatasourceAccessGuard(stringRedisTemplate, new ObjectMapper(), DEFAULT_PERM);
    }

    private void snapshot(String json) {
        when(valueOperations.get(SNAPSHOT_KEY)).thenReturn(json);
    }

    // ── 放行路径 ──────────────────────────────────────

    @Test
    @DisplayName("创建者本人（create_by == 操作人名）直接放行，不读 Redis")
    void ownerMatchAllowed() {
        DatasourceAccessGuard guard = newGuard();
        assertDoesNotThrow(() -> guard.assureWriteAccess("alice", "42", "alice"));
        org.mockito.Mockito.verifyNoInteractions(valueOperations);
    }

    @Test
    @DisplayName("权限快照含管理权限码 → 放行（admin/业务员等管理角色路径）")
    void adminPermAllowed() {
        DatasourceAccessGuard guard = newGuard();
        snapshot("{\"menuPaths\":[],\"permCodes\":[\"warehouse:view\",\"warehouse:datasource:manage\"],\"apiPaths\":[]}");
        assertDoesNotThrow(() -> guard.assureWriteAccess("alice", "42", "bob"));
    }

    @Test
    @DisplayName("无主历史数据源（create_by=system）+ 持管理权限码 → 放行")
    void ownerlessWithAdminPermAllowed() {
        DatasourceAccessGuard guard = newGuard();
        snapshot("{\"permCodes\":[\"warehouse:datasource:manage\"]}");
        assertDoesNotThrow(() -> guard.assureWriteAccess("system", "42", "bob"));
    }

    // ── 拦截路径（fail-closed） ─────────────────────────

    @Test
    @DisplayName("非创建者且快照无管理权限码 → 403")
    void nonOwnerWithoutPermBlocked() {
        DatasourceAccessGuard guard = newGuard();
        snapshot("{\"permCodes\":[\"warehouse:view\"]}");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assureWriteAccess("alice", "42", "bob"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("权限快照缺失（会话过期）→ 403")
    void missingSnapshotBlocked() {
        DatasourceAccessGuard guard = newGuard();
        when(valueOperations.get(SNAPSHOT_KEY)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assureWriteAccess("alice", "42", "bob"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("Redis 异常 → 403（fail-closed）")
    void redisFailureBlocked() {
        DatasourceAccessGuard guard = newGuard();
        when(valueOperations.get(anyString())).thenThrow(new IllegalStateException("redis down"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assureWriteAccess("alice", "42", "bob"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("操作人身份缺失（X-Operator-Id 非数字/null）→ 403")
    void missingIdentityBlocked() {
        DatasourceAccessGuard guard = newGuard();
        assertThrows(BusinessException.class, () -> guard.assureWriteAccess("alice", null, "bob"));
        assertThrows(BusinessException.class, () -> guard.assureWriteAccess("alice", "not-a-number", "bob"));
        org.mockito.Mockito.verifyNoInteractions(valueOperations);
    }

    @Test
    @DisplayName("快照 JSON 损坏 → 403")
    void corruptedSnapshotBlocked() {
        DatasourceAccessGuard guard = newGuard();
        snapshot("not-json{{{");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assureWriteAccess("alice", "42", "bob"));
        assertEquals(403, ex.getCode());
    }

    // ── 属性可配置 ────────────────────────────────────

    @Test
    @DisplayName("管理权限码可经 aidemo.warehouse.datasource-admin-perm 属性替换")
    void customPermCodeHonored() {
        DatasourceAccessGuard custom = new DatasourceAccessGuard(
                stringRedisTemplate, new ObjectMapper(), "warehouse:datasource:admin");
        when(valueOperations.get(SNAPSHOT_KEY))
                .thenReturn("{\"permCodes\":[\"warehouse:datasource:admin\"]}");
        // 自定义码放行
        assertDoesNotThrow(() -> custom.assureWriteAccess("alice", "42", "bob"));
        // 默认码不再放行
        when(valueOperations.get(SNAPSHOT_KEY))
                .thenReturn("{\"permCodes\":[\"warehouse:datasource:manage\"]}");
        assertThrows(BusinessException.class, () -> custom.assureWriteAccess("alice", "42", "bob"));
    }
}
