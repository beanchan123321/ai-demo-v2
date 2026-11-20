//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB - 角色组越权检查支撑：新增 getGroupGrantedRoleIds 批量解析组授予角色（COD-AUTH-03）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysRoleGroup;
import com.aidemo.api.admin.vo.SysRoleGroupDetailVO;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 角色组 Service 接口
 */
public interface SysRoleGroupService {

    SysRoleGroup getById(Long id);

    /**
     * 关键字 + 单位筛选分页查询
     */
    PageResult<SysRoleGroup> page(Integer pageNum, Integer pageSize, String keyword, Long deptId);

    /**
     * 查询全部未删除角色组（用户分配下拉用）
     */
    List<SysRoleGroup> listAll();

    /**
     * 角色组详情（含组内角色及单位、关联用户数）
     */
    SysRoleGroupDetailVO getDetail(Long groupId);

    /**
     * 新增角色组（含组内角色）
     */
    boolean save(SysRoleGroup group, List<Long> roleIds);

    /**
     * 更新角色组（全量覆盖组内角色，变更后失效受影响用户的权限缓存）
     */
    boolean updateById(SysRoleGroup group, List<Long> roleIds);

    /**
     * 删除角色组（逻辑删，清理组-角色/用户-角色组关联并失效权限缓存）
     */
    boolean removeById(Long groupId);

    /**
     * 批量删除角色组
     */
    boolean removeByIds(List<Long> groupIds);

    /**
     * 同步用户的角色组关联（全量覆盖），并失效该用户的权限缓存
     */
    void syncUserGroups(Long userId, List<Long> groupIds);

    /**
     * 查询用户加入的角色组ID列表
     */
    List<Long> getUserGroupIds(Long userId);

    /**
     * 【2026-11-15 FIX COD-AUTH-03】批量解析角色组授予的角色 ID（去重并集，单条 IN 查询）。
     * 供用户改绑角色组入口的越权检查（syncUserGroups 前校验目标组授予的角色不高于操作人）使用。
     *
     * @param groupIds 角色组 ID 集合
     * @return 组授予角色 ID 并集（去重；入参空返回空列表）
     */
    List<Long> getGroupGrantedRoleIds(java.util.Collection<Long> groupIds);
}
