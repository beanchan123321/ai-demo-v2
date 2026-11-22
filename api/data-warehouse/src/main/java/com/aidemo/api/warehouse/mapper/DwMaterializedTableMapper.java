package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwMaterializedTable;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DwMaterializedTableMapper {

    List<DwMaterializedTable> selectEnabledList();

    List<DwMaterializedTable> selectAll();

    DwMaterializedTable selectById(@Param("id") Long id);

    DwMaterializedTable selectByTableName(@Param("tableName") String tableName);

    int insert(DwMaterializedTable entity);

    int update(DwMaterializedTable entity);

    int deleteById(@Param("id") Long id);
}
