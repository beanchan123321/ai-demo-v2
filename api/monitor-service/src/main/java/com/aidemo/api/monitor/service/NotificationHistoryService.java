package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 通知历史记录服务接口
 */
public interface NotificationHistoryService {
    
    /**
     * 分页查询通知历史
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    PageResult<MonitorNotificationHistory> page(Long ruleId, String ruleName, String channelType,
                                                   String sendStatus, Integer pageNum, Integer pageSize);
    
    /**
     * 根据 ID 获取详情
     */
    MonitorNotificationHistory getById(Long id);

    /**
     * 按告警事件查询关联通知记录
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorNotificationHistory> listByEventId(Long eventId);
}
