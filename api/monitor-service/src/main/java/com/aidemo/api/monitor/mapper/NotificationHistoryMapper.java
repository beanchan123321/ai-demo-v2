package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 通知历史 Mapper 接口
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 Javadoc 补齐
@Mapper
public interface NotificationHistoryMapper {

    /**
     * 插入通知历史
     *
     * @param history 通知历史实体
     * @return 影响行数（1=成功）
     */
    int insert(MonitorNotificationHistory history);

    /**
     * 统计指定规则的通知历史条数（通知上限判断用）
     *
     * @param ruleId 规则 ID
     * @return 该规则的通知历史总数
     */
    int countByRuleId(@Param("ruleId") Long ruleId);

    /**
     * 根据 ID 查询通知历史
     *
     * @param id 历史记录 ID
     * @return 历史记录；不存在时返回 null
     */
    MonitorNotificationHistory selectById(@Param("id") Long id);

    /**
     * 分页查询历史记录（ruleId 精确、ruleName 模糊、渠道类型与发送状态精确过滤）
     *
     * @param ruleId      规则 ID 精确过滤（可空）
     * @param ruleName    规则名称模糊关键字（可空）
     * @param channelType 渠道类型精确过滤（可空）
     * @param sendStatus  发送状态精确过滤（可空）
     * @param offset      分页起始偏移
     * @param limit       每页条数
     * @return 当前页历史记录列表
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    List<MonitorNotificationHistory> selectPage(@Param("ruleId") Long ruleId,
                                                  @Param("ruleName") String ruleName,
                                                  @Param("channelType") String channelType,
                                                  @Param("sendStatus") String sendStatus,
                                                  @Param("offset") int offset,
                                                  @Param("limit") int limit);

    /**
     * 查询总数（有界：最多数 countLimit 行，过滤条件与分页查询一致）
     *
     * @param ruleId      规则 ID 精确过滤（可空）
     * @param ruleName    规则名称模糊关键字（可空）
     * @param channelType 渠道类型精确过滤（可空）
     * @param sendStatus  发送状态精确过滤（可空）
     * @param countLimit  计数上限
     * @return 满足条件的历史记录总数（最多统计 countLimit 行）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    Integer selectCount(@Param("ruleId") Long ruleId,
                        @Param("ruleName") String ruleName,
                        @Param("channelType") String channelType,
                        @Param("sendStatus") String sendStatus,
                        @Param("countLimit") int countLimit);

    /**
     * 按告警事件查询关联通知记录（需求 5.9 告警管理-详情数据关联）
     *
     * @param eventId 告警事件 ID
     * @return 该事件的全部通知记录
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorNotificationHistory> selectByEventId(@Param("eventId") Long eventId);

    /**
     * 查询待重试的失败通知（重试 Job 用）
     *
     * @param maxRetry 重试次数上限（未达到该次数的失败记录参与重试）
     * @param limit    本轮候选条数上限
     * @return 待重试通知列表
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorNotificationHistory> selectRetryCandidates(@Param("maxRetry") int maxRetry, @Param("limit") int limit);

    /**
     * 更新重试结果
     *
     * @param id           历史记录 ID
     * @param sendStatus   重试后的发送状态
     * @param errorMessage 失败信息（成功时为 null）
     * @param retryCount   已重试次数
     * @return 影响行数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int updateRetryResult(@Param("id") Long id, @Param("sendStatus") String sendStatus,
                          @Param("errorMessage") String errorMessage, @Param("retryCount") int retryCount);
}