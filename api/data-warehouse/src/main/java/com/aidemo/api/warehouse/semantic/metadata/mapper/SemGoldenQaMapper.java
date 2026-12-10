package com.aidemo.api.warehouse.semantic.metadata.mapper;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemGoldenQa;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 标准问答对与回归评测集 Mapper（SQL 统一位于 SemGoldenQaMapper.xml）。
 */
@Mapper
public interface SemGoldenQaMapper {
    SemGoldenQa selectById(@Param("id") Long id);

    List<SemGoldenQa> selectList(@Param("routeType") String routeType,
                                 @Param("status") String status,
                                 @Param("keyword") String keyword);

    int insert(SemGoldenQa qa);

    int updateById(SemGoldenQa qa);

    int softDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);
}
