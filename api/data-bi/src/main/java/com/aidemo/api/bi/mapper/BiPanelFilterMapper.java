package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface BiPanelFilterMapper {

    BiPanelFilter selectById(@Param("id") Long id);

    List<BiPanelFilter> selectByPanelId(@Param("panelId") Long panelId);

    int insert(BiPanelFilter entity);

    int updateById(BiPanelFilter entity);

    int deleteById(@Param("id") Long id);

    int deleteByPanelId(@Param("panelId") Long panelId);
}
