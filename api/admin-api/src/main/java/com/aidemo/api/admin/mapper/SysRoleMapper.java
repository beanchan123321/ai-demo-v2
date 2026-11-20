//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-011 角色互斥矩阵：新增 selectByIds 批量取角色（角色码解析一次 IN 查询，避免逐个 selectById）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 角色 Mapper 接口
 */
@Mapper
public interface SysRoleMapper {

    SysRole selectById(Long id);

    SysRole selectByRoleCode(@Param("roleCode") String roleCode);

    /** 按 ID 集合批量查询角色（SEC-011 互斥矩阵解析 role_code 用） //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    List<SysRole> selectByIds(@Param("ids") List<Long> ids);

    List<SysRole> selectList(@Param("roleName") String roleName);

    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 单位筛选/分页查询
    List<SysRole> selectPage(@Param("roleName") String roleName, @Param("deptId") Long deptId,
                             @Param("offset") int offset, @Param("limit") int limit);

    long countList(@Param("roleName") String roleName, @Param("deptId") Long deptId);

    int insert(SysRole role);

    int updateById(SysRole role);

    int deleteById(Long id);

    /** 软删并改写 role_code（原code_del_id）释放唯一索引 2026-10-23 [NEW] by [GLM] CHB */
    int markDeletedWithCodeRename(@Param("id") Long id);
}
