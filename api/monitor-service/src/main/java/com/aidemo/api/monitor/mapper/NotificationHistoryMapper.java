package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 通知历史 Mapper 接口
 */
@Mapper
public interface NotificationHistoryMapper {
    
    /**
     * 插入通知历史
     */
    int insert(MonitorNotificationHistory history);

    int countByRuleId(@Param("ruleId") Long ruleId);

    MonitorNotificationHistory selectById(@Param("id") Long id);
    
    /**
     * 分页查询历史记录
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    List<MonitorNotificationHistory> selectPage(@Param("ruleId") Long ruleId,
                                                  @Param("ruleName") String ruleName,
                                                  @Param("channelType") String channelType,
                                                  @Param("sendStatus") String sendStatus,
                                                  @Param("offset") int offset,
                                                  @Param("limit") int limit);

    /**
     * 查询总数（有界：最多数 countLimit 行）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    Integer selectCount(@Param("ruleId") Long ruleId,
                        @Param("ruleName") String ruleName,
                        @Param("channelType") String channelType,
                        @Param("sendStatus") String sendStatus,
                        @Param("countLimit") int countLimit);

    /**
     * 按告警事件查询关联通知记录（需求 5.9 告警管理-详情数据关联）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorNotificationHistory> selectByEventId(@Param("eventId") Long eventId);

    /**
     * 查询待重试的失败通知（重试 Job 用）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorNotificationHistory> selectRetryCandidates(@Param("maxRetry") int maxRetry, @Param("limit") int limit);

    /**
     * 更新重试结果
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int updateRetryResult(@Param("id") Long id, @Param("sendStatus") String sendStatus,
                          @Param("errorMessage") String errorMessage, @Param("retryCount") int retryCount);
}
