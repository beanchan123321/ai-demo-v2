package com.aidemo.api.warehouse.semantic.metadata.mapper;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 语义模型 Mapper（SQL 统一位于 SemModelMapper.xml）。
 */
@Mapper
public interface SemModelMapper {
    SemModel selectById(@Param("id") Long id);

    SemModel selectByCode(@Param("code") String code);

    List<SemModel> selectList(@Param("keyword") String keyword,
                              @Param("approvalStatus") String approvalStatus);

    int countByCode(@Param("code") String code, @Param("excludeId") Long excludeId);

    int insert(SemModel model);

    int updateById(SemModel model);

    int updateApprovalStatus(@Param("id") Long id,
                             @Param("approvalStatus") String approvalStatus,
                             @Param("version") Integer version,
                             @Param("approvedBy") String approvedBy,
                             @Param("updateBy") String updateBy);

    int softDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);
}
