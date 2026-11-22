package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiRowPermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface BiRowPermissionMapper {
    /**
     * 按数据集查询行级权限规则（读路径按创建者隔离）。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：list 读路径补 create_by=operator 过滤，
     * 他人与历史无 create_by 行（fail-closed）不再对非属主可见。
     */
    List<BiRowPermission> selectByDatasetId(@Param("datasetId") Long datasetId, @Param("operator") String operator);
    List<BiRowPermission> selectByTarget(@Param("targetType") String targetType, @Param("targetId") Long targetId);
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 归属校验前置：按主键查单条（含 create_by）
    BiRowPermission selectById(@Param("id") Long id);
    int insert(BiRowPermission entity);
    int updateById(BiRowPermission entity);
    int deleteById(@Param("id") Long id);
    int deleteByDatasetId(@Param("datasetId") Long datasetId);
}
