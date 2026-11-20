//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysPermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 权限 Mapper 接口
 */
@Mapper
public interface SysPermissionMapper {

    SysPermission selectById(Long id);

    List<SysPermission> selectByMenuId(@Param("menuId") Long menuId);

    List<SysPermission> selectByPermType(@Param("permType") Integer permType);

    List<SysPermission> selectList(@Param("permType") Integer permType, @Param("menuId") Long menuId);

    List<SysPermission> selectPage(@Param("permType") Integer permType, @Param("menuId") Long menuId, @Param("offset") int offset, @Param("limit") int limit);

    /**
     * 根据用户 ID 查询其所有角色的权限列表
     */
    List<SysPermission> selectByUserId(@Param("userId") Long userId);

    /**
     * 根据角色 ID 查询其所有权限列表（用于 getRoleMenus）
     */
    List<SysPermission> selectByRoleId(@Param("roleId") Long roleId);

    /**
     * 根据用户 ID 查询其有权访问的菜单 ID 列表（仅页面权限 perm_type=0）
     */
    List<Long> selectMenuIdsByUserId(@Param("userId") Long userId);

    /**
     * 反查持有某权限的用户 ID 列表（直配角色 + 角色组），用于权限变更后失效用户权限缓存
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    List<Long> selectUserIdsByPermissionId(@Param("permissionId") Long permissionId);

    long countList(@Param("permType") Integer permType, @Param("menuId") Long menuId);

    int insert(SysPermission permission);

    int updateById(SysPermission permission);

    int deleteById(Long id);
}
