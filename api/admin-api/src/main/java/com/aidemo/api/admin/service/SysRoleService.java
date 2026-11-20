//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-011 角色互斥矩阵：新增 getRoleCodesByIds 供 Controller/Service 解析角色码集合
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 角色编码保护：新增 isBuiltInRole(Long id) 供 Controller 复用 delete 的内置判定（update 禁改内置 roleCode，COD-AUTH-03）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.vo.SysRoleDetailVO;
import com.aidemo.common.result.PageResult;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 角色 Service 接口
 */
public interface SysRoleService {

    SysRole getById(Long id);

    /**
     * 查询所有未删除角色（下拉列表等场景，Controller 不得直接注入 Mapper）
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    List<SysRole> listAll();

    /**
     * 根据角色编码查询角色
     */
    SysRole getByRoleCode(String roleCode);

    /**
     * 【SEC-011】按角色 ID 集合批量解析 role_code（一次 IN 查询）。
     * 供用户改绑角色入口校验互斥矩阵使用，Controller 不直接触 Mapper。
     * //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
     *
     * @param ids 角色 ID 集合
     * @return roleId → roleCode（不存在的 ID 不在结果中）
     */
    Map<Long, String> getRoleCodesByIds(Collection<Long> ids);

    /**
     * 获取角色的菜单ID列表
     */
    List<Long> getRoleMenuIds(Long roleId);

    /**
     * 获取角色的权限ID列表
     */
    List<Long> getRolePermissionIds(Long roleId);

    /** 权限回显（字符串化：雪花 ID 超 JS 安全整数） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    java.util.List<String> getRolePermissionIdsAsStrings(Long roleId);

    /**
     * 获取角色的用户ID列表
     */
    List<Long> getRoleUserIds(Long roleId);

    /**
     * 分配角色菜单
     */
    void assignMenus(Long roleId, List<Long> menuIds);

    /**
     * 分配角色权限
     */
    void assignPermissions(Long roleId, List<Long> permissionIds);

    /**
     * 分配角色用户
     */
    void assignUsers(Long roleId, List<Long> userIds);

    /**
     * 分页查询角色
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 增加单位筛选
    PageResult<SysRole> pageRoles(Integer pageNum, Integer pageSize, String roleName, Long deptId);

    /**
     * 查询角色详情（含所属单位与关联数量统计）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 角色详情
    SysRoleDetailVO getRoleDetail(Long roleId);

    boolean save(SysRole role);

    boolean updateById(SysRole role);

    boolean removeById(Long id);

    /**
     * 【2026-11-15 FIX】内置角色判定（复用 removeById 的既有规则：id ≤ 1000 或 role_code 属预置编码）。
     * 供 update 入口复用——内置角色禁止修改 roleCode（roleCode 是互斥矩阵与 api_path 授权的关联键，
     * 改码可绕过矩阵或把普通角色改成 SUPER_ADMIN 等敏感码）。
     *
     * @param id 角色 ID
     * @return true=内置角色；角色不存在返回 false
     */
    boolean isBuiltInRole(Long id);
}
