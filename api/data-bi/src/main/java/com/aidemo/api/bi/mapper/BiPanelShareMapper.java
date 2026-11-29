package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelShare;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiPanelShareMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelShareMapper {
/**
 * 对按大屏ID 执行查询 操作。
 */
    List<BiPanelShare> selectByPanelId(@Param("panelId") Long panelId);
/**
 * 对按ID 执行查询 操作。
 */
    BiPanelShare selectById(@Param("id") Long id);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelShare entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
    /**
    * 对按目标 执行删除 操作。
     *
    * @param panelId 参数。
    * @param targetType 参数。
     */
    int deleteByTarget(@Param("panelId") Long panelId,
                       @Param("targetType") String targetType,
                       @Param("targetId") Long targetId);
}
