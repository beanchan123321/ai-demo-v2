package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwDatasetTableMapper {
    DwDatasetTable selectById(@Param("id") Long id);
    List<DwDatasetTable> selectByGroupId(@Param("groupId") Long groupId);
    List<DwDatasetTable> selectList(@Param("groupId") Long groupId,
                                    @Param("keyword") String keyword,
                                    @Param("offset") int offset,
                                    @Param("pageSize") int pageSize);
    int countList(@Param("groupId") Long groupId, @Param("keyword") String keyword);
    DwDatasetTable selectByName(@Param("name") String name);
    DwDatasetTable selectByDorisTable(@Param("dorisTable") String dorisTable);
    int insert(DwDatasetTable table);
    int updateById(DwDatasetTable table);
    int deleteById(@Param("id") Long id);
    int countByDatasourceId(@Param("datasourceId") Long datasourceId);

    /** 被引用的数据集名称名单（删除数据源拦截时展示） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    java.util.List<String> selectNamesByDatasourceId(@Param("datasourceId") Long datasourceId);

    /** 按数据源取数据集列表（API 调度刷新后重路由 doris_table） */
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    java.util.List<DwDatasetTable> selectByDatasourceId(@Param("datasourceId") Long datasourceId);

    /** 引用该数据源的数据集信息（详情弹窗展示） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    java.util.List<java.util.Map<String, Object>> selectRefDatasetInfos(@Param("datasourceId") Long datasourceId);

    // 数据集被大屏引用的两条查询（selectRefPanelNames / selectRefPanelInfos）已移除：
    // 原实现跨库直查 data_bi，单独启动 data-warehouse 会报错；改由 data-bi 的
    // /api/bi/panel/refs/by-dataset/{datasetId} 提供，见 DataBiClient。
    //@AI-GEN:2026-10-22 [DEL] by CHB
}
