package com.aidemo.api.warehouse.semantic.metadata.mapper;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 语义维度 Mapper（SQL 统一位于 SemDimensionMapper.xml）。
 */
@Mapper
public interface SemDimensionMapper {
    SemDimension selectById(@Param("id") Long id);

    List<SemDimension> selectByModelId(@Param("modelId") Long modelId);

    List<SemDimension> selectList(@Param("modelId") Long modelId,
                                  @Param("keyword") String keyword,
                                  @Param("status") String status);

    int countByModelAndCode(@Param("modelId") Long modelId,
                            @Param("code") String code,
                            @Param("excludeId") Long excludeId);

    int insert(SemDimension dimension);

    int updateById(SemDimension dimension);

    int softDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);
}
