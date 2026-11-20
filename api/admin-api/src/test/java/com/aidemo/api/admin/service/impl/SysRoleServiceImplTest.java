//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysRolePermission;
import com.aidemo.api.admin.entity.SysUserRole;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysRoleMenuMapper;
import com.aidemo.api.admin.mapper.SysRolePermissionMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 角色权限分配单元测试。
 * <p>覆盖权限分配的三条关键约束：
 * <ul>
 *   <li>不存在/已停用的权限点必须被过滤，不能写入 sys_role_permission；</li>
 *   <li>分配权限不得隐式改写 sys_role_menu（菜单授权由独立接口维护）；</li>
 *   <li>分配后按最新授权重建权限快照，重建失败才降级删除（避免 401 强制下线）。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class SysRoleServiceImplTest {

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
        // IdUtil 是静态注入的雪花发号器，单测不启动 Spring 容器，需手动初始化
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1, 1));
        // 存量用例不涉及互斥矩阵，注入空组策略（互斥专项用例见 SysRoleMutexGuardTest）
        service = new SysRoleServiceImpl(sysRoleMapper, sysRoleMenuMapper, sysRolePermissionMapper,
                sysUserRoleMapper, sysPermissionMapper, sysMenuMapper, sysDepartmentService,
                stringRedisTemplate, tokenService,
                new com.aidemo.api.admin.support.RoleMutexPolicy(List.of()));
    }

    private SysRole role(long id) {
        SysRole role = new SysRole();
        role.setId(id);
        role.setRoleCode("TEST_ROLE");
        role.setStatus(1);
        role.setDeleted(0);
        return role;
    }

    private SysPermission permission(long id, int status) {
        SysPermission permission = new SysPermission();
        permission.setId(id);
        permission.setPermCode("test:perm:" + id);
        permission.setStatus(status);
        permission.setDeleted(0);
        return permission;
    }

    @Test
    @DisplayName("分配权限：过滤不存在/停用的权限点，且不隐式改写菜单授权")
    void assignPermissionsFiltersInvalidIdsAndKeepsMenuAuthorizationUntouched() {
        when(sysRoleMapper.selectById(1L)).thenReturn(role(1L));
        when(sysPermissionMapper.selectById(1001L)).thenReturn(permission(1001L, 1));
        when(sysPermissionMapper.selectById(1002L)).thenReturn(permission(1002L, 0));
        when(sysPermissionMapper.selectById(9999L)).thenReturn(null);
        when(sysUserRoleMapper.selectByRoleId(1L)).thenReturn(List.of());

        service.assignPermissions(1L, List.of(1001L, 1002L, 9999L, 1001L));

        // SEC-024 批量化：改为校验 batchInsert 一次写入且只含有效权限点 1001
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysRolePermission>> captor = ArgumentCaptor.forClass(List.class);
        verify(sysRolePermissionMapper, times(1)).batchInsert(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals(1001L, captor.getValue().get(0).getPermissionId());
        assertEquals(1L, captor.getValue().get(0).getRoleId());

        // 菜单授权由 assignMenus 独立维护，分配权限不应写 sys_role_menu
        verify(sysRoleMenuMapper, never()).batchInsert(any());
        verify(sysRolePermissionMapper).deleteByRoleId(1L);
    }

    @Test
    @DisplayName("分配权限：按最新授权重建权限快照，而不是直接删快照")
    void assignPermissionsRebuildsPermissionSnapshot() {
        when(sysRoleMapper.selectById(1L)).thenReturn(role(1L));
        when(sysPermissionMapper.selectById(1001L)).thenReturn(permission(1001L, 1));
        SysUserRole userRole = new SysUserRole();
        userRole.setRoleId(1L);
        userRole.setUserId(7L);
        when(sysUserRoleMapper.selectByRoleId(1L)).thenReturn(List.of(userRole));

        service.assignPermissions(1L, List.of(1001L));

        verify(tokenService).refreshPermissionCache(7L);
        verify(stringRedisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("分配权限：快照重建失败时降级为删除，让下次请求重新登录自愈")
    void assignPermissionsFallsBackToEvictWhenRefreshFails() {
        when(sysRoleMapper.selectById(1L)).thenReturn(role(1L));
        when(sysPermissionMapper.selectById(1001L)).thenReturn(permission(1001L, 1));
        SysUserRole userRole = new SysUserRole();
        userRole.setRoleId(1L);
        userRole.setUserId(7L);
        when(sysUserRoleMapper.selectByRoleId(1L)).thenReturn(List.of(userRole));
        doThrow(new RuntimeException("redis down")).when(tokenService).refreshPermissionCache(anyLong());

        service.assignPermissions(1L, List.of(1001L));

        verify(stringRedisTemplate).delete("auth:permissions:7");
    }
}
