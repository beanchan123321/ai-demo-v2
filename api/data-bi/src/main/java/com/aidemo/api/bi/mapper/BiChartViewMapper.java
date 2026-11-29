package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiChartView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiChartViewMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiChartViewMapper {
/**
 * 对按ID 执行查询 操作。
 */
    BiChartView selectById(@Param("id") Long id);
/**
 * 对按大屏ID 执行查询 操作。
 */
    List<BiChartView> selectByPanelId(@Param("panelId") Long panelId);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiChartView entity);
    /**
     * 批量插入图表（foreach 多值 INSERT，SEC-024）：替代批量保存路径的循环单条 insert。
     * // by [GLM] CHB
     */
    int insertBatch(@Param("list") List<BiChartView> list);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiChartView entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
/**
 * 对按TableID 执行统计 操作。
 */
    int countByTableId(@Param("tableId") Long tableId);
    /**
     * 绑定指定数据集的图表所属看板 ID 集合（去重，单条查询）。
     * // by [GLM] CHB COD-AUTH：AI 分析端点按 datasetId 反查引用看板做可读性校验。
     */
    List<Long> selectPanelIdsByDatasetId(@Param("tableId") Long tableId);
}
