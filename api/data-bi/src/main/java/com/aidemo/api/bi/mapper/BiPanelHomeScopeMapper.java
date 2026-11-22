//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelHomeScope;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 驾驶舱首页作用域绑定 Mapper
 */
@Mapper
public interface BiPanelHomeScopeMapper {

    /** 按作用域查绑定（USER/ROLE_GROUP 各至多一条） */
    BiPanelHomeScope selectByScope(@Param("scopeType") String scopeType, @Param("scopeId") Long scopeId);

    /** 查角色组绑定（多组按更新时间倒序，最近设置的优先） */
    List<BiPanelHomeScope> selectRoleGroupBindings(@Param("groupIds") List<Long> groupIds);

    /** 查某类型的全部绑定（管理页展示） */
    List<BiPanelHomeScope> selectByScopeType(@Param("scopeType") String scopeType);

    /** 查全部绑定 */
    List<BiPanelHomeScope> selectAll();

    /** 插入或更新（同作用域仅绑定一个面板） */
    int upsert(BiPanelHomeScope scope);

    /** 删除作用域绑定 */
    int deleteByScope(@Param("scopeType") String scopeType, @Param("scopeId") Long scopeId);

    /** 大屏删除时级联清理绑定 */
    int deleteByPanelId(@Param("panelId") Long panelId);

    /** 查询用户所属的启用角色组 ID 列表（跨库只读 sys_user） */
    List<Long> selectUserGroupIds(@Param("userId") Long userId);

    /** 跨库只读：用户所属启用角色 ID 列表 */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    List<Long> selectUserRoleIds(@Param("userId") Long userId);

    /** 角色级首页绑定（多角色按绑定更新时间倒序） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    List<BiPanelHomeScope> selectRoleBindings(@Param("roleIds") List<Long> roleIds);
}
