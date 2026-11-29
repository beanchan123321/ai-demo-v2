package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiPanelFilterMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelFilterMapper {
/**
 * 对按ID 执行查询 操作。
 */
    BiPanelFilter selectById(@Param("id") Long id);
/**
 * 对按大屏ID 执行查询 操作。
 */
    List<BiPanelFilter> selectByPanelId(@Param("panelId") Long panelId);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelFilter entity);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiPanelFilter entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
}
