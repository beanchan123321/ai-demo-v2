// by [GLM] ZR
package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiTemplateUsage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiTemplateUsageMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiTemplateUsageMapper {
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiTemplateUsage usage);
    /** 按模板查询使用记录，按使用时间倒序 */
/**
 * 对按模板ID 执行查询 操作。
 */
    List<BiTemplateUsage> selectByTemplateId(@Param("templateId") Long templateId);
}
