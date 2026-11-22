package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiChartView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface BiChartViewMapper {

    BiChartView selectById(@Param("id") Long id);

    List<BiChartView> selectByPanelId(@Param("panelId") Long panelId);

    int insert(BiChartView entity);

    /**
     * 批量插入图表（foreach 多值 INSERT，SEC-024）：替代批量保存路径的循环单条 insert。
     * //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
     */
    int insertBatch(@Param("list") List<BiChartView> list);

    int updateById(BiChartView entity);

    int deleteById(@Param("id") Long id);

    int deleteByPanelId(@Param("panelId") Long panelId);

    int countByTableId(@Param("tableId") Long tableId);

    /**
     * 绑定指定数据集的图表所属看板 ID 集合（去重，单条查询）。
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：AI 分析端点按 datasetId 反查引用看板做可读性校验。
     */
    java.util.List<Long> selectPanelIdsByDatasetId(@Param("tableId") Long tableId);
}
