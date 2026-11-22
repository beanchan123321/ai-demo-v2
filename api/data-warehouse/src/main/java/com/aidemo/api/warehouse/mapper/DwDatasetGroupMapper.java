package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwDatasetGroupMapper {
    List<DwDatasetGroup> selectAll();
    DwDatasetGroup selectById(@Param("id") Long id);
    List<DwDatasetGroup> selectByPid(@Param("pid") Long pid);
    int insert(DwDatasetGroup group);
    int updateById(DwDatasetGroup group);
    int deleteById(@Param("id") Long id);
    int countByPid(@Param("pid") Long pid);
}
