package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BiPanelTemplateMapper {

    List<BiPanelTemplate> selectAll();

    BiPanelTemplate selectById(@Param("id") Long id);

    /**
     * 轻量元数据（不含 panel_style/panel_data/charts/snapshot 大字段）。
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：/usages 读路径归属校验前置，不取大 JSON。
     */
    BiPanelTemplate selectMetaById(@Param("id") Long id);

    int insert(BiPanelTemplate entity);

    int updateById(BiPanelTemplate entity);

    int deleteById(@Param("id") Long id);
}
