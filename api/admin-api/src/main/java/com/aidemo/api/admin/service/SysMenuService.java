//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysMenu;

import java.util.List;

/**
 * 菜单 Service 接口
 */
public interface SysMenuService {

    SysMenu getById(Long id);

    /**
     * 查询所有未删除菜单（Controller 不得直接注入 Mapper）
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    List<SysMenu> listAll();

    /**
     * 获取菜单树形结构
     */
    List<SysMenu> getMenuTree();

    /**
     * 获取当前用户可见的菜单树（仅状态正常且可见的菜单）
     */
    List<SysMenu> getCurrentUserMenuTree();

    boolean save(SysMenu menu);

    boolean updateById(SysMenu menu);

    boolean removeById(Long id);

    long countByParentId(Long parentId);
}
