//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 告警事件 Mapper 接口
 */
@Mapper
public interface MonitorAlertEventMapper {

    /** 插入告警事件 */
    int insert(MonitorAlertEvent event);

    /** 根据 ID 查询 */
    MonitorAlertEvent selectById(@Param("id") Long id);

    /** 分页查询（关键词匹配规则名称/指标名称，可按告警类型、告警等级、站内已读过滤；excludeSystem 时排除系统预置告警） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（excludeSystem：SYSTEM 事件仅管理员可见）
    List<MonitorAlertEvent> selectPage(@Param("keyword") String keyword,
                                        @Param("alertType") String alertType,
                                        @Param("alertLevel") String alertLevel,
                                        @Param("siteRead") Integer siteRead,
                                        @Param("excludeSystem") boolean excludeSystem,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    /** 查询总数（有界：最多数 countLimit 行） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（excludeSystem：SYSTEM 事件仅管理员可见）
    //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB（countLimit 有界计数）
    Integer selectCount(@Param("keyword") String keyword,
                        @Param("alertType") String alertType,
                        @Param("alertLevel") String alertLevel,
                        @Param("siteRead") Integer siteRead,
                        @Param("excludeSystem") boolean excludeSystem,
                        @Param("countLimit") int countLimit);

    /** 导出勾选 ids（一次 IN 查询，替代循环 selectById） //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB */
    List<MonitorAlertEvent> selectByIds(@Param("ids") List<Long> ids);

    /** 查询站内未读事件（轮询接口用，按触发时间倒序；excludeSystem 时排除系统预置告警） */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    List<MonitorAlertEvent> selectUnread(@Param("limit") int limit, @Param("excludeSystem") boolean excludeSystem);

    /** 标记站内已读 */
    int markSiteRead(@Param("id") Long id);

    /**
     * 追加通知分发备注（邮件发送失败/被抑制时写回告警事件，保证"触发了但没收到"可追溯）
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    int appendNotificationNote(@Param("id") Long id, @Param("note") String note);

    /** 批量标记站内已读（excludeSystem 时不动系统预置告警） */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    int markAllSiteRead(@Param("excludeSystem") boolean excludeSystem);

    /** 逻辑删除 */
    int delete(@Param("id") Long id);

    /** 批量逻辑删除 */
    int batchDelete(@Param("ids") List<Long> ids);
}
