package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwDatasource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwDatasourceMapper {

    DwDatasource selectById(@Param("id") Long id);

    /**
     * //@AI-GEN:2026-11-06 [NEW] by [GLM] CHB - 批量按 ID 查数据源（列表页名称回填去 N+1，压测 P1）
     */
    List<DwDatasource> selectByIds(@Param("ids") List<Long> ids);

    List<DwDatasource> selectList(@Param("type") String type,
                                   @Param("keyword") String keyword,
                                   @Param("offset") int offset,
                                   @Param("pageSize") int pageSize);

    int countList(@Param("type") String type, @Param("keyword") String keyword);

    DwDatasource selectByNameAndType(@Param("name") String name, @Param("type") String type);

    int insert(DwDatasource entity);

    int updateById(DwDatasource entity);

    int deleteById(@Param("id") Long id);
}
