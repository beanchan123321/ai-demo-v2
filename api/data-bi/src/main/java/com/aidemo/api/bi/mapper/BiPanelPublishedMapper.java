// by [GLM] ZR
package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelPublished;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiPanelPublishedMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelPublishedMapper {
/**
 * 对Or更新 执行插入 操作。
 */
    int insertOrUpdate(BiPanelPublished entity);
/**
 * 对按大屏ID 执行查询 操作。
 */
    BiPanelPublished selectByPanelId(@Param("panelId") Long panelId);
/**
 * 对按大屏ID列表 执行查询 操作。
 */
    List<BiPanelPublished> selectByPanelIds(@Param("panelIds") List<Long> panelIds);
}
