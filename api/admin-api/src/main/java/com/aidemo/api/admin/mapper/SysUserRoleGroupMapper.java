//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-024 批量插入：新增 batchInsert（单条语句 foreach），消除同步用户角色组循环 N+1
package com.aidemo.api.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户-角色组关联 Mapper 接口
 */
@Mapper
public interface SysUserRoleGroupMapper {

    /**
     * 查询用户加入的角色组ID列表
     */
    List<Long> selectGroupIdsByUserId(@Param("userId") Long userId);

    /**
     * 按角色组反查用户ID列表（用于权限缓存失效）
     */
    List<Long> selectUserIdsByGroupIds(@Param("groupIds") List<Long> groupIds);

    /**
     * 按用户 ID 集合批量查询用户-角色组关联（导出组装「角色组」列，避免逐用户查询 N+1）。
     */
    List<com.aidemo.api.admin.entity.SysUserRoleGroup> selectByUserIds(@Param("userIds") List<Long> userIds);

    int insert(@Param("userId") Long userId, @Param("groupId") Long groupId);

    /** SEC-024：单条语句批量插入（foreach），消除循环 N+1 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    int batchInsert(@Param("userId") Long userId, @Param("groupIds") List<Long> groupIds);

    int deleteByUserId(@Param("userId") Long userId);

    int deleteByGroupIds(@Param("groupIds") List<Long> groupIds);

    /** 按用户 ID 集合批量清理关联（删除用户时级联） 2026-10-23 [NEW] by [GLM] CHB */
    int deleteByUserIds(@Param("userIds") List<Long> userIds);
}
