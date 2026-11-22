// SEC-024 批量插入：新增 batchInsert（单条语句 foreach），消除分配角色用户循环 N+1
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysUserRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户-角色关联 Mapper 接口
 */
@Mapper
public interface SysUserRoleMapper {

    int insert(SysUserRole userRole);

    /** SEC-024：单条语句批量插入（foreach），消除循环 N+1 // */
    int batchInsert(@Param("list") List<SysUserRole> userRoles);

    List<SysUserRole> selectByRoleId(@Param("roleId") Long roleId);

    List<SysUserRole> selectByUserId(@Param("userId") Long userId);

    /** 查询用户的角色 ID 列表（sys_user_role 为用户角色唯一事实来源，替代原 sys_user.role_ids 冗余列） */
    List<Long> selectRoleIdsByUserId(@Param("userId") Long userId);

    /** 按用户 ID 集合批量查询关联（列表页回填 roleIds，避免逐行 N+1） */
    List<SysUserRole> selectByUserIds(@Param("userIds") java.util.List<Long> userIds);

    int deleteByRoleId(@Param("roleId") Long roleId);

    int deleteByUserId(@Param("userId") Long userId);

    /** 按用户 ID 集合批量清理关联（删除用户时级联） */
    int deleteByUserIds(@Param("userIds") java.util.List<Long> userIds);
}
