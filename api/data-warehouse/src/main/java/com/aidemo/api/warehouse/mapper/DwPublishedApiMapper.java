//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwPublishedApi;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwPublishedApiMapper {

    DwPublishedApi selectById(@Param("id") Long id);

    DwPublishedApi selectByCode(@Param("apiCode") String apiCode);

    DwPublishedApi selectByDatasetId(@Param("datasetId") Long datasetId);

    List<DwPublishedApi> selectAll();

    int insert(DwPublishedApi entity);

    int updateById(DwPublishedApi entity);

    int deleteById(@Param("id") Long id);
}
