//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-024 批量插入：新增 batchInsert（单条语句 foreach），消除分配菜单循环 N+1
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysRoleMenu;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 角色-菜单关联 Mapper 接口
 */
@Mapper
public interface SysRoleMenuMapper {

    List<SysRoleMenu> selectByRoleId(@Param("roleId") Long roleId);

    /** 按角色查已授权菜单 ID */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    java.util.List<Long> selectMenuIdsByRoleId(@Param("roleId") Long roleId);

    /** 查询用户通过角色直接绑定的菜单 ID */
    List<Long> selectMenuIdsByUserId(@Param("userId") Long userId);

    int insert(SysRoleMenu roleMenu);

    /** SEC-024：单条语句批量插入（foreach），消除循环 N+1 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    int batchInsert(@Param("list") List<SysRoleMenu> roleMenus);

    int deleteByRoleId(@Param("roleId") Long roleId);
}
