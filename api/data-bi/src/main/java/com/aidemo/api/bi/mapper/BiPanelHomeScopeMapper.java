// by [GLM] ZR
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
    /**
    * 对按作用域 执行查询 操作。
     *
    * @param scopeType 参数。
     */
    BiPanelHomeScope selectByScope(@Param("scopeType") String scopeType, @Param("scopeId") Long scopeId);
    /** 查角色组绑定（多组按更新时间倒序，最近设置的优先） */
/**
 * 对角色分组Bindings 执行查询 操作。
 */
    List<BiPanelHomeScope> selectRoleGroupBindings(@Param("groupIds") List<Long> groupIds);
    /** 查某类型的全部绑定（管理页展示） */
/**
 * 对按作用域Type 执行查询 操作。
 */
    List<BiPanelHomeScope> selectByScopeType(@Param("scopeType") String scopeType);
    /** 查全部绑定 */
/**
 * 对全部 执行查询 操作。
 */
    List<BiPanelHomeScope> selectAll();
    /** 插入或更新（同作用域仅绑定一个面板） */
/**
 * 处理upsert。
 */
    int upsert(BiPanelHomeScope scope);
    /** 删除作用域绑定 */
    /**
    * 对按作用域 执行删除 操作。
     *
    * @param scopeType 参数。
     */
    int deleteByScope(@Param("scopeType") String scopeType, @Param("scopeId") Long scopeId);
    /** 大屏删除时级联清理绑定 */
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
    /** 查询用户所属的启用角色组 ID 列表（跨库只读 sys_user） */
/**
 * 对用户分组ID列表 执行查询 操作。
 */
    List<Long> selectUserGroupIds(@Param("userId") Long userId);
    /** 跨库只读：用户所属启用角色 ID 列表 */
    // by [GLM] ZR
/**
 * 对用户角色ID列表 执行查询 操作。
 */
    List<Long> selectUserRoleIds(@Param("userId") Long userId);
    /** 角色级首页绑定（多角色按绑定更新时间倒序） */
    // by [GLM] ZR
/**
 * 对角色Bindings 执行查询 操作。
 */
    List<BiPanelHomeScope> selectRoleBindings(@Param("roleIds") List<Long> roleIds);
}
