package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetJoin;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwDatasetJoinMapper {
    List<DwDatasetJoin> selectByDatasetId(@Param("datasetId") Long datasetId);
    int insert(DwDatasetJoin entity);
    int updateById(DwDatasetJoin entity);
    int deleteById(@Param("id") Long id);
    int deleteByDatasetId(@Param("datasetId") Long datasetId);
}
