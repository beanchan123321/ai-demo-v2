package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.ChannelConfigDTO;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.common.result.PageResult;

/**
 * 通知渠道服务接口
 */
public interface NotificationChannelService {
    
    /**
     * 分页查询渠道列表
     */
    PageResult<NotificationChannel> page(ChannelConfigDTO request);
    
    /**
     * 根据 ID 获取渠道详情
     */
    NotificationChannel getById(Long id);
    
    /**
     * 创建通知渠道
     */
    void create(ChannelConfigDTO request);
    
    /**
     * 更新通知渠道
     */
    void update(Long id, ChannelConfigDTO request);
    
    /**
     * 删除通知渠道
     */
    void delete(Long id);
    
    /**
     * 测试渠道连接
     */
    String testConnection(Long id);

    /**
     * 启用/禁用渠道
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    void toggle(Long id, Integer enabled);
}
