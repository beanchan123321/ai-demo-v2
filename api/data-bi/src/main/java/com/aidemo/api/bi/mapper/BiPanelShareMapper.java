package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelShare;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BiPanelShareMapper {

    List<BiPanelShare> selectByPanelId(@Param("panelId") Long panelId);

    BiPanelShare selectById(@Param("id") Long id);

    int insert(BiPanelShare entity);

    int deleteById(@Param("id") Long id);

    int deleteByPanelId(@Param("panelId") Long panelId);

    int deleteByTarget(@Param("panelId") Long panelId,
                       @Param("targetType") String targetType,
                       @Param("targetId") Long targetId);
}
