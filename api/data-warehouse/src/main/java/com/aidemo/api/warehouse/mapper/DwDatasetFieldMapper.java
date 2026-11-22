//@AI-GEN:2026-10-16 [MOD] by [GLM] CHB
package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetField;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwDatasetFieldMapper {
    List<DwDatasetField> selectByTableId(@Param("tableId") Long tableId);
    DwDatasetField selectById(@Param("id") Long id);
    int batchInsert(@Param("list") List<DwDatasetField> fields);
    int updateById(DwDatasetField field);
    int updateSchemaMetadata(@Param("field") DwDatasetField field);
    int deleteByTableId(@Param("tableId") Long tableId);

    /** 表结构重提取时仅删除物理字段，保留计算字段 */
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 重提取保留计算字段
    int deletePhysicalByTableId(@Param("tableId") Long tableId);
    int deleteById(@Param("id") Long id);
    int deleteByTableIdAndOriginName(@Param("tableId") Long tableId, @Param("originName") String originName);
}
