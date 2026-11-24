package com.aidemo.api.monitor.service.impl;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.mapper.NotificationHistoryMapper;
import com.aidemo.api.monitor.service.NotificationHistoryService;
import com.aidemo.common.result.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 通知历史记录服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationHistoryServiceImpl implements NotificationHistoryService {
    
    private final NotificationHistoryMapper notificationHistoryMapper;

    /** 分页 COUNT 上限：避免通知历史大范围 COUNT 拖住分页 */
    private static final int COUNT_CAP = 10000;

    @Override
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询）
    public PageResult<MonitorNotificationHistory> page(Long ruleId, String ruleName, String channelType,
                                                        String sendStatus, Integer pageNum, Integer pageSize) {
        log.debug("[page] 分页查询通知历史：ruleName={}, pageNum={}, pageSize={}", ruleName, pageNum, pageSize);

        int actualPageNum = pageNum != null && pageNum > 0 ? Math.min(pageNum, 2000) : 1;
        int actualPageSize = pageSize != null && pageSize > 0 ? Math.min(pageSize, 200) : 10;
        int offset = (actualPageNum - 1) * actualPageSize;

        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escRuleName = SqlLikeEscape.escape(ruleName);
        Integer total = notificationHistoryMapper.selectCount(ruleId, escRuleName, channelType, sendStatus, COUNT_CAP);
        List<MonitorNotificationHistory> list = notificationHistoryMapper.selectPage(
            ruleId, escRuleName, channelType, sendStatus, offset, actualPageSize);

        return PageResult.of(list, (long) total, actualPageNum, actualPageSize);
    }
    
    @Override
    public MonitorNotificationHistory getById(Long id) {
        log.debug("[getById] 查询通知历史详情，id={}", id);

        MonitorNotificationHistory history = notificationHistoryMapper.selectById(id);
        if (history == null) {
            throw new IllegalArgumentException("通知历史不存在：" + id);
        }
        return history;
    }

    /**
     * 按告警事件查询关联通知记录
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @Override
    public List<MonitorNotificationHistory> listByEventId(Long eventId) {
        return notificationHistoryMapper.selectByEventId(eventId);
    }
}
