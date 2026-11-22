package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DwDatasetRecommendMapper {

    DwDatasetRecommend selectByDatasetId(@Param("datasetId") Long datasetId);

    int insert(DwDatasetRecommend entity);

    int update(DwDatasetRecommend entity);

    int upsert(DwDatasetRecommend entity);
}
