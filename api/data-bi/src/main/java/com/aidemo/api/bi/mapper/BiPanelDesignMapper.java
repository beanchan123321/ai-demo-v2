package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelDesign;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface BiPanelDesignMapper {

    List<BiPanelDesign> selectByPanelId(@Param("panelId") Long panelId);

    BiPanelDesign selectByComponentId(@Param("panelId") Long panelId, @Param("componentId") String componentId);

    int insert(BiPanelDesign entity);

    int updateById(BiPanelDesign entity);

    int deleteById(@Param("id") Long id);

    int deleteByPanelId(@Param("panelId") Long panelId);

    int batchInsert(@Param("list") List<BiPanelDesign> list);
}
