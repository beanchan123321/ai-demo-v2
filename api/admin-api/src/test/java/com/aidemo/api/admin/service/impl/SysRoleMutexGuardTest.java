//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-011 assignUsers 互斥校验单测：互斥角色同授拒绝且不产生半写、非互斥放行、超管角色不受影响
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysUserRole;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysRoleMenuMapper;
import com.aidemo.api.admin.mapper.SysRolePermissionMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.api.admin.support.RoleMutexPolicy;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 【SEC-011】SysRoleServiceImpl.assignUsers 角色互斥矩阵单测。
 * 默认互斥组 = SYS_ADMIN(6) ↔ DATA_AUDITOR(7)，对应 init.sql 种子三权分立角色。
 */
@ExtendWith(MockitoExtension.class)
class SysRoleMutexGuardTest {

    private static final long ROLE_SYS_ADMIN = 6L;
    private static final long ROLE_DATA_AUDITOR = 7L;
    private static final long ROLE_SUPER_ADMIN = 1L;
    private static final long ROLE_USER = 4L;

    @Mock private SysRoleMapper sysRoleMapper;
    @Mock private SysRoleMenuMapper sysRoleMenuMapper;
    @Mock private SysRolePermissionMapper sysRolePermissionMapper;
    @Mock private SysUserRoleMapper sysUserRoleMapper;
    @Mock private SysPermissionMapper sysPermissionMapper;
    @Mock private SysMenuMapper sysMenuMapper;
    @Mock private SysDepartmentService sysDepartmentService;
    @Mock private StringRedisTemplate stringRedisTemplate;
    @Mock private TokenService tokenService;

    private SysRoleServiceImpl service;

    @BeforeEach
    void setUp() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1, 1));
        service = new SysRoleServiceImpl(sysRoleMapper, sysRoleMenuMapper, sysRolePermissionMapper,
                sysUserRoleMapper, sysPermissionMapper, sysMenuMapper, sysDepartmentService,
                stringRedisTemplate, tokenService,
                new RoleMutexPolicy(List.of("SYS_ADMIN,DATA_AUDITOR")));
    }

    private SysRole role(long id, String code) {
        SysRole role = new SysRole();
        role.setId(id);
        role.setRoleCode(code);
        role.setRoleName(code);
        role.setStatus(1);
        role.setDeleted(0);
        return role;
    }

    private SysUserRole userRole(long userId, long roleId) {
        SysUserRole ur = new SysUserRole();
        ur.setId(userId * 100 + roleId);
        ur.setUserId(userId);
        ur.setRoleId(roleId);
        return ur;
    }

    /** 通用桩：角色存在 + 该角色当前用户名单（deleteByRoleId 前查询） */
    private void stubRoleAndMembers(SysRole targetRole, List<Long> oldMembers) {
        when(sysRoleMapper.selectById(targetRole.getId())).thenReturn(targetRole);
        when(sysUserRoleMapper.selectByRoleId(targetRole.getId()))
                .thenReturn(oldMembers.stream().map(u -> userRole(u, targetRole.getId())).toList());
    }

    @Test
    @DisplayName("互斥角色同授：用户已持 SYS_ADMIN 再授 DATA_AUDITOR → 403 且不删旧关联（无半写）")
    void shouldRejectMutexAssignment() {
        SysRole auditor = role(ROLE_DATA_AUDITOR, "DATA_AUDITOR");
        stubRoleAndMembers(auditor, List.of());
        when(sysUserRoleMapper.selectByUserIds(List.of(100L))).thenReturn(List.of(userRole(100L, ROLE_SYS_ADMIN)));
        when(sysRoleMapper.selectByIds(anyList())).thenReturn(List.of(
                role(ROLE_SYS_ADMIN, "SYS_ADMIN"), role(ROLE_DATA_AUDITOR, "DATA_AUDITOR")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assignUsers(ROLE_DATA_AUDITOR, List.of(100L)));
        assertEquals(403, ex.getCode());
        // 文案不含角色明细（防信息泄露）
        assertTrue(ex.getMessage().contains("互斥"));
        // 校验在删除旧关联之前发生，事务内不产生任何写入
        verify(sysUserRoleMapper, never()).deleteByRoleId(anyLong());
        verify(sysUserRoleMapper, never()).insert(any(com.aidemo.api.admin.entity.SysUserRole.class));
    }

    @Test
    @DisplayName("非互斥角色：用户已持 SYS_ADMIN 再授 USER → 正常分配")
    void shouldAllowNonMutexAssignment() {
        SysRole user = role(ROLE_USER, "USER");
        stubRoleAndMembers(user, List.of());
        when(sysUserRoleMapper.selectByUserIds(List.of(100L))).thenReturn(List.of(userRole(100L, ROLE_SYS_ADMIN)));
        when(sysRoleMapper.selectByIds(anyList())).thenReturn(List.of(
                role(ROLE_SYS_ADMIN, "SYS_ADMIN"), role(ROLE_USER, "USER")));

        service.assignUsers(ROLE_USER, List.of(100L));

        verify(sysUserRoleMapper).deleteByRoleId(ROLE_USER);
        verify(sysUserRoleMapper).batchInsert(any());
        verify(tokenService).refreshPermissionCache(100L);
    }

    @Test
    @DisplayName("超管角色不受互斥矩阵影响：授 SUPER_ADMIN 照常放行（既有红线保持）")
    void shouldAllowSuperAdminRoleAssignment() {
        SysRole superAdmin = role(ROLE_SUPER_ADMIN, "SUPER_ADMIN");
        stubRoleAndMembers(superAdmin, List.of());
        when(sysUserRoleMapper.selectByUserIds(List.of(100L))).thenReturn(List.of(userRole(100L, ROLE_SYS_ADMIN)));
        when(sysRoleMapper.selectByIds(anyList())).thenReturn(List.of(
                role(ROLE_SYS_ADMIN, "SYS_ADMIN"), role(ROLE_SUPER_ADMIN, "SUPER_ADMIN")));

        service.assignUsers(ROLE_SUPER_ADMIN, List.of(100L));

        verify(sysUserRoleMapper).deleteByRoleId(ROLE_SUPER_ADMIN);
    }

    @Test
    @DisplayName("互斥组未配置（空组）→ 校验直通，保持原行为")
    void shouldBypassWhenNoGroupsConfigured() {
        SysRoleServiceImpl noPolicyService = new SysRoleServiceImpl(sysRoleMapper, sysRoleMenuMapper,
                sysRolePermissionMapper, sysUserRoleMapper, sysPermissionMapper, sysMenuMapper,
                sysDepartmentService, stringRedisTemplate, tokenService, new RoleMutexPolicy(List.of()));
        SysRole auditor = role(ROLE_DATA_AUDITOR, "DATA_AUDITOR");
        when(sysRoleMapper.selectById(ROLE_DATA_AUDITOR)).thenReturn(auditor);
        when(sysUserRoleMapper.selectByRoleId(ROLE_DATA_AUDITOR)).thenReturn(List.of());

        noPolicyService.assignUsers(ROLE_DATA_AUDITOR, List.of(100L));

        verify(sysUserRoleMapper).deleteByRoleId(ROLE_DATA_AUDITOR);
    }

    @Test
    @DisplayName("批量名单中任一用户命中互斥 → 整单拒绝")
    void shouldRejectWhenAnyUserInBatchConflicts() {
        SysRole auditor = role(ROLE_DATA_AUDITOR, "DATA_AUDITOR");
        stubRoleAndMembers(auditor, List.of());
        when(sysUserRoleMapper.selectByUserIds(List.of(200L, 201L)))
                .thenReturn(List.of(userRole(200L, ROLE_USER), userRole(201L, ROLE_SYS_ADMIN)));
        when(sysRoleMapper.selectByIds(anyList())).thenReturn(List.of(
                role(ROLE_SYS_ADMIN, "SYS_ADMIN"), role(ROLE_DATA_AUDITOR, "DATA_AUDITOR"),
                role(ROLE_USER, "USER")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assignUsers(ROLE_DATA_AUDITOR, List.of(200L, 201L)));
        assertEquals(403, ex.getCode());
        verify(sysUserRoleMapper, never()).deleteByRoleId(anyLong());
    }
}
