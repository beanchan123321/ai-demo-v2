package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DwDatasetDigestMapper {

    DwDatasetDigest selectByDatasetId(@Param("datasetId") Long datasetId);

    int insert(DwDatasetDigest entity);

    int update(DwDatasetDigest entity);

    int upsert(DwDatasetDigest entity);
}
