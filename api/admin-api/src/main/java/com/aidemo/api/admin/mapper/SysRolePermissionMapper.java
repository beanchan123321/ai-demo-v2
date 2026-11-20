//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-024 批量插入：新增 batchInsert（单条语句 foreach），消除分配权限/菜单权限链循环 N+1
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysRolePermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 角色-权限关联 Mapper 接口
 */
@Mapper
public interface SysRolePermissionMapper {

    List<SysRolePermission> selectByRoleId(@Param("roleId") Long roleId);

    int insert(SysRolePermission rolePermission);

    /** SEC-024：单条语句批量插入（foreach），消除循环 N+1 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    int batchInsert(@Param("list") List<SysRolePermission> rolePermissions);

    int deleteByRoleId(@Param("roleId") Long roleId);
}
