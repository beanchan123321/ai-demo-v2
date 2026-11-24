// 微应用注册中心 Mapper；Overview 聚合查询复用本 Mapper（任务写域只允许新增本 Mapper 文件）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysMicroApp;
import com.aidemo.api.admin.vo.OverviewVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 微应用注册中心 Mapper。
 *
 * <p>末尾的 Overview 统计方法使用跨库全限定表名（sys_user / data_bi / data_warehouse），
 * 由 ai_user 账号既有授权支撑；每个方法单独一次查询，Service 侧逐段容错。</p>
 */
@Mapper
public interface SysMicroAppMapper {

    /** 关键字（appCode/appName 模糊）+ 状态分页查询 */
    List<SysMicroApp> selectPage(@Param("keyword") String keyword,
                                 @Param("status") Integer status,
                                 @Param("offset") int offset,
                                 @Param("limit") int limit);

    long countPage(@Param("keyword") String keyword, @Param("status") Integer status);

    /** 启用清单（status=1 AND deleted=0，sort_order asc） */
    List<SysMicroApp> selectEnabled();

    SysMicroApp selectById(@Param("id") Long id);

    /** appCode 唯一性校验：不过滤 deleted（唯一索引覆盖已删行） */
    SysMicroApp selectByAppCode(@Param("appCode") String appCode);

    int insert(SysMicroApp app);

    /** 更新可编辑字段（app_code 不在更新列，契约禁止修改） */
    int updateById(SysMicroApp app);

    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    int logicalDelete(@Param("id") Long id);

    // ---------- 首页 Overview 聚合统计（跨库，失败由 Service 逐段兜底） ----------

    Long countOverviewUsers();

    Long countOverviewPanels();

    Long countOverviewDatasets();

    Long countOverviewAlerts();

    List<OverviewVO.DashboardVO> selectOverviewDashboards();
}
