package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.common.result.PageResult;

/**
 * 监控规则服务接口
 */
public interface MonitorRuleService {
    
    /**
     * 分页查询监控规则
     */
    PageResult<MonitorRule> page(MonitorRuleRequest request);
    
    /**
     * 根据 ID 获取规则详情
     */
    MonitorRule getById(Long id);
    
    /**
     * 创建监控规则
     */
    void create(MonitorRuleRequest request);
    
    /**
     * 更新监控规则
     */
    void update(Long id, MonitorRuleRequest request);
    
    /**
     * 删除规则（逻辑删除）
     */
    void delete(Long id);
    
    /**
     * 启用/禁用规则
     */
    void toggleEnabled(Long id, Boolean enabled);

    /** 重置规则通知统计次数 */
    void resetNotificationCount(Long id);
}
