//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-011 互斥策略纯逻辑单测
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 2026-11-15 FIX 回归：分号组内分隔兼容、畸形配置（组内 <2 码）fail-fast 抛 IllegalArgumentException
package com.aidemo.api.admin.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RoleMutexPolicy 单元测试（SEC-011 三权互斥矩阵纯逻辑）。
 * <p>【2026-11-15 FIX】分隔规则：条目内分号分隔多个组、逗号分隔组内角色码；
 * 不含分号的旧式条目整条视为单个逗号组；解析后组内 &lt;2 码 fail-fast 抛 IllegalArgumentException。</p>
 */
class RoleMutexPolicyTest {

    @Test
    @DisplayName("默认组：SYS_ADMIN+DATA_AUDITOR 共存 → 命中互斥组")
    void shouldDetectDefaultMutexConflict() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR"));
        assertEquals("SYS_ADMIN,DATA_AUDITOR",
                policy.findConflictingGroup(Set.of("SYS_ADMIN", "DATA_AUDITOR")));
    }

    @Test
    @DisplayName("角色码大小写不敏感")
    void shouldBeCaseInsensitive() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("sys_admin,data_auditor"));
        assertEquals("sys_admin,data_auditor",
                policy.findConflictingGroup(List.of("Sys_Admin", "data_auditor")));
    }

    @Test
    @DisplayName("同组仅一个角色 → 无冲突；跨组角色 → 无冲突")
    void shouldPassWhenNoConflict() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR"));
        assertNull(policy.findConflictingGroup(Set.of("SYS_ADMIN")));
        assertNull(policy.findConflictingGroup(Set.of("SYS_ADMIN", "SUPER_ADMIN", "BUSINESS_USER")));
        assertNull(policy.findConflictingGroup(Set.of()));
        assertNull(policy.findConflictingGroup(null));
    }

    @Test
    @DisplayName("三角色组：组内任意两个共存即冲突")
    void shouldDetectConflictInThreeRoleGroup() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("A,B,C"));
        assertEquals("A,B,C", policy.findConflictingGroup(Set.of("A", "C")));
        assertEquals("A,B,C", policy.findConflictingGroup(Set.of("B", "C")));
    }

    @Test
    @DisplayName("多组配置：任一组命中即返回该组定义")
    void shouldCheckAllGroups() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR", "X,Y"));
        assertEquals("X,Y", policy.findConflictingGroup(Set.of("X", "Y")));
    }

    // ========== 2026-11-15 FIX：分号作组内分隔与 fail-fast ==========

    @Test
    @DisplayName("分号作组内分隔：\"SYS_ADMIN;DATA_AUDITOR\" 与旧逗号组等价（扁平 key 形态）")
    void shouldSplitGroupBySemicolon() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN;DATA_AUDITOR"));
        assertEquals("SYS_ADMIN;DATA_AUDITOR",
                policy.findConflictingGroup(Set.of("SYS_ADMIN", "DATA_AUDITOR")));
    }

    @Test
    @DisplayName("逗号与分号混用：\"SYS_ADMIN,DATA_AUDITOR;A,B\" = 单个四码互斥组")
    void shouldTreatSpecAsSingleGroupWithMixedSeparators() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR;A,B"));
        assertEquals("SYS_ADMIN,DATA_AUDITOR;A,B",
                policy.findConflictingGroup(Set.of("SYS_ADMIN", "DATA_AUDITOR")));
        assertEquals("SYS_ADMIN,DATA_AUDITOR;A,B", policy.findConflictingGroup(Set.of("A", "B")));
        assertEquals("SYS_ADMIN,DATA_AUDITOR;A,B", policy.findConflictingGroup(Set.of("SYS_ADMIN", "A")));
        assertNull(policy.findConflictingGroup(Set.of("SYS_ADMIN", "OTHER_CODE")));
    }

    @Test
    @DisplayName("尾部空段容错：\"SYS_ADMIN,DATA_AUDITOR;\" 不报错")
    void shouldTolerateTrailingSemicolon() {
        RoleMutexPolicy policy = new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR;"));
        assertEquals(1, policy.getGroupSpecs().size());
    }

    @Test
    @DisplayName("畸形配置 fail-fast：组内仅 1 个角色码 → IllegalArgumentException（不再静默丢弃）")
    void shouldFailFastOnSingleCodeGroup() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new RoleMutexPolicy(List.of("ONLY_ONE")));
        assertTrue(ex.getMessage().contains("少于 2 个"));
    }

    @Test
    @DisplayName("畸形配置 fail-fast：Spring 扁平 key 逗号串被宽松绑定拆成多条单码 → 启动失败")
    void shouldFailFastOnRelaxedBindingSplit() {
        // aidemo.security.role-mutex-groups=SYS_ADMIN,DATA_AUDITOR 经宽松绑定后到达策略的形态
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new RoleMutexPolicy(List.of("SYS_ADMIN", "DATA_AUDITOR")));
        assertTrue(ex.getMessage().contains("SYS_ADMIN"));
    }

    @Test
    @DisplayName("空串/null 项仍被忽略（不参与 fail-fast）")
    void shouldIgnoreBlankSpecs() {
        RoleMutexPolicy policy = new RoleMutexPolicy(java.util.Arrays.asList("", "  ", null));
        assertTrue(policy.getGroupSpecs().isEmpty());
        assertNull(policy.findConflictingGroup(Set.of("ANY", "OTHER")));
    }
}
