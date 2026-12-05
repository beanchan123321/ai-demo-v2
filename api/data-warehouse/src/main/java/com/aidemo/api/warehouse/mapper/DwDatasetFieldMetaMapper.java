package com.aidemo.api.warehouse.mapper;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
@Mapper
public interface DwDatasetFieldMetaMapper {
    List<DwDatasetFieldMeta> selectByDatasetId(@Param("datasetId") Long datasetId);
    int insert(DwDatasetFieldMeta entity);
    int batchInsert(@Param("list") List<DwDatasetFieldMeta> list);
    int deleteByDatasetId(@Param("datasetId") Long datasetId);
    int updateSemanticRole(@Param("datasetId") Long datasetId,
                           @Param("fieldName") String fieldName,
                           @Param("semanticRole") String semanticRole);
}
