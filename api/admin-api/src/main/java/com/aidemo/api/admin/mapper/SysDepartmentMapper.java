//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysDepartment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 部门管理 Mapper
 */
@Mapper
public interface SysDepartmentMapper {

    /**
     * 根据ID查询
     */
    SysDepartment selectById(@Param("id") Long id);

    /**
     * 按 ID 集合批量查询（用户导出回填部门名，消除 N+1）
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    List<SysDepartment> selectByIds(@Param("ids") List<Long> ids);

    /**
     * 查询全部部门（逻辑删除过滤，用于树形构建）
     */
    List<SysDepartment> selectAll();

    /**
     * 条件查询列表
     */
    List<SysDepartment> selectList(@Param("name") String name, @Param("status") Integer status);

    /**
     * 查询指定部门的子数量
     */
    int countByParentId(@Param("parentId") Long parentId);

    /**
     * 新增
     */
    int insert(SysDepartment department);

    /**
     * 根据ID更新
     */
    int updateById(SysDepartment department);

    /**
     * 根据ID逻辑删除
     */
    int deleteById(@Param("id") Long id);
}
