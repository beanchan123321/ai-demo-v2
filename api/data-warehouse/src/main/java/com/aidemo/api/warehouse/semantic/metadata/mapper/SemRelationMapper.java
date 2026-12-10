package com.aidemo.api.warehouse.semantic.metadata.mapper;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 语义模型关联拓扑 Mapper（SQL 统一位于 SemRelationMapper.xml）。
 */
@Mapper
public interface SemRelationMapper {
    SemRelation selectById(@Param("id") Long id);

    List<SemRelation> selectList(@Param("modelId") Long modelId,
                                 @Param("status") String status);

    int countByCode(@Param("code") String code, @Param("excludeId") Long excludeId);

    int insert(SemRelation relation);

    int updateById(SemRelation relation);

    int updateStatus(@Param("id") Long id,
                     @Param("status") String status,
                     @Param("updateBy") String updateBy);

    int softDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);
}
