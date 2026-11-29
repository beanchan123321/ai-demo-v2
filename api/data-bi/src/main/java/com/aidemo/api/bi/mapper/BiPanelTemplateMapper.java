package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiPanelTemplateMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelTemplateMapper {
/**
 * 对全部 执行查询 操作。
 */
    List<BiPanelTemplate> selectAll();
/**
 * 对按ID 执行查询 操作。
 */
    BiPanelTemplate selectById(@Param("id") Long id);
    /**
     * 轻量元数据（不含 panel_style/panel_data/charts/snapshot 大字段）。
     * // by [GLM] CHB COD-AUTH：/usages 读路径归属校验前置，不取大 JSON。
     */
    BiPanelTemplate selectMetaById(@Param("id") Long id);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelTemplate entity);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiPanelTemplate entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
}
