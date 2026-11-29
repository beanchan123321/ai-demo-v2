package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelLink;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
/**
 * BiPanelLinkMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelLinkMapper {
/**
 * 对按ID 执行查询 操作。
 */
    BiPanelLink selectById(@Param("id") Long id);
/**
 * 对按大屏ID 执行查询 操作。
 */
    BiPanelLink selectByPanelId(@Param("panelId") Long panelId);
/**
 * 对按令牌 执行查询 操作。
 */
    BiPanelLink selectByToken(@Param("token") String token);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelLink entity);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiPanelLink entity);
/**
 * 对按大屏ID 执行删除 操作。
 */
    int deleteByPanelId(@Param("panelId") Long panelId);
}
