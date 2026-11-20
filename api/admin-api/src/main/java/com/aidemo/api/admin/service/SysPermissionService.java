//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 权限 Service 接口
 */
public interface SysPermissionService {

    SysPermission getById(Long id);

    /**
     * 查询所有未删除权限（Controller 不得直接注入 Mapper）
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    List<SysPermission> listAll();

    /**
     * 根据菜单ID查询权限列表
     */
    List<SysPermission> getByMenuId(Long menuId);

    /**
     * 根据权限类型查询权限列表
     */
    List<SysPermission> getByPermType(Integer permType);

    /**
     * 分页查询权限
     */
    PageResult<SysPermission> pagePermissions(Integer pageNum, Integer pageSize, Integer permType, Long menuId);

    boolean save(SysPermission permission);

    boolean updateById(SysPermission permission);

    boolean removeById(Long id);
}
