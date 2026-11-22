package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelLink;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BiPanelLinkMapper {

    BiPanelLink selectById(@Param("id") Long id);

    BiPanelLink selectByPanelId(@Param("panelId") Long panelId);

    BiPanelLink selectByToken(@Param("token") String token);

    int insert(BiPanelLink entity);

    int updateById(BiPanelLink entity);

    int deleteByPanelId(@Param("panelId") Long panelId);
}
