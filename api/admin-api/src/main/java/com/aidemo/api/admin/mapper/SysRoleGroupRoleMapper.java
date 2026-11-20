//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-024 批量插入：新增 batchInsert（单条语句 foreach），消除角色组同步成员循环 N+1
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB - 角色组越权检查支撑：新增 selectRoleIdsByGroupIds 批量查组授予角色（IN 单语句，禁循环内查 Mapper，COD-AUTH-03）
package com.aidemo.api.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 角色组-角色关联 Mapper 接口
 */
@Mapper
public interface SysRoleGroupRoleMapper {

    /**
     * 查询角色组包含的角色ID列表
     */
    List<Long> selectRoleIdsByGroupId(@Param("groupId") Long groupId);

    /**
     * 【2026-11-15 FIX】批量查询多个角色组授予的角色 ID（DISTINCT 去重并集）。
     * 供用户改绑角色组入口的越权检查（syncUserGroups 前校验目标组授予的角色）使用，
     * 单条 IN 语句替代逐组循环查询。
     *
     * @param groupIds 角色组 ID 集合（非空）
     * @return 组授予角色 ID 并集（去重）
     */
    List<Long> selectRoleIdsByGroupIds(@Param("groupIds") List<Long> groupIds);

    int insert(@Param("groupId") Long groupId, @Param("roleId") Long roleId);

    /** SEC-024：单条语句批量插入（foreach），消除循环 N+1 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    int batchInsert(@Param("groupId") Long groupId, @Param("roleIds") List<Long> roleIds);

    int deleteByGroupId(@Param("groupId") Long groupId);

    int deleteByGroupIds(@Param("groupIds") List<Long> groupIds);
}
