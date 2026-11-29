package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelDesign;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiPanelDesignMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelDesignMapper {
/**
 * 对按大屏ID 执行查询 操作。
 */
    List<BiPanelDesign> selectByPanelId(@Param("panelId") Long panelId);
    /**
    * 对按ComponentID 执行查询 操作。
     *
    * @param panelId 参数。
     */
    BiPanelDesign selectByComponentId(@Param("panelId") Long panelId, @Param("componentId") String componentId);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelDesign entity);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiPanelDesign entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
/**
 * 对批量 执行插入 操作。
 */
    int batchInsert(@Param("list") List<BiPanelDesign> list);
}
