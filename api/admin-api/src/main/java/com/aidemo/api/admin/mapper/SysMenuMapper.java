//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysMenu;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 菜单 Mapper 接口
 */
@Mapper
public interface SysMenuMapper {

    SysMenu selectById(Long id);

    List<SysMenu> selectList();

    /**
     * 根据用户ID查询其所有角色的菜单路径
     */
    List<String> selectPathsByUserId(@Param("userId") Long userId);

    long countByParentId(@Param("parentId") Long parentId);

    int insert(SysMenu menu);

    int updateById(SysMenu menu);

    int deleteById(Long id);
}
