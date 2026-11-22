//@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelPublished;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BiPanelPublishedMapper {

    int insertOrUpdate(BiPanelPublished entity);

    BiPanelPublished selectByPanelId(@Param("panelId") Long panelId);

    List<BiPanelPublished> selectByPanelIds(@Param("panelIds") List<Long> panelIds);
}
