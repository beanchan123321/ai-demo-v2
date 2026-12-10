package com.aidemo.api.warehouse.semantic.metadata.mapper;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 语义指标 Mapper（SQL 统一位于 SemMetricMapper.xml）。
 */
@Mapper
public interface SemMetricMapper {
    SemMetric selectById(@Param("id") Long id);

    SemMetric selectByCode(@Param("code") String code);

    List<SemMetric> selectList(@Param("modelId") Long modelId,
                               @Param("keyword") String keyword,
                               @Param("approvalStatus") String approvalStatus);

    int countByCode(@Param("code") String code, @Param("excludeId") Long excludeId);

    int insert(SemMetric metric);

    int updateById(SemMetric metric);

    int updateApprovalStatus(@Param("id") Long id,
                             @Param("approvalStatus") String approvalStatus,
                             @Param("version") Integer version,
                             @Param("approvedBy") String approvedBy,
                             @Param("updateBy") String updateBy);

    int softDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);
}
