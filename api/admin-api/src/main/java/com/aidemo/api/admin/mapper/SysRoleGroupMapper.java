//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysRoleGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 角色组 Mapper 接口
 */
@Mapper
public interface SysRoleGroupMapper {

    SysRoleGroup selectById(Long id);

    SysRoleGroup selectByGroupName(@Param("groupName") String groupName);

    /**
     * 关键字（名称/编码模糊）+ 单位筛选分页查询
     */
    List<SysRoleGroup> selectPage(@Param("keyword") String keyword, @Param("deptId") Long deptId,
                                  @Param("offset") int offset, @Param("limit") int limit);

    long countList(@Param("keyword") String keyword, @Param("deptId") Long deptId);

    /**
     * 查询全部未删除角色组（下拉选择用）
     */
    List<SysRoleGroup> selectList();

    int insert(SysRoleGroup group);

    int updateById(SysRoleGroup group);

    int deleteById(Long id);

    int deleteByIds(@Param("ids") List<Long> ids);
}
