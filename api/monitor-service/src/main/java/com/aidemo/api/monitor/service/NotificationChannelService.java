//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc 补齐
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
     *
     * @param request 分页与过滤条件（name 模糊/type/channelRole 过滤）
     * @return 分页结果
     */
    PageResult<NotificationChannel> page(ChannelConfigDTO request);

    /**
     * 根据 ID 获取渠道详情
     *
     * @param id 渠道 ID
     * @return 渠道详情；不存在时返回 null
     */
    NotificationChannel getById(Long id);

    /**
     * 创建通知渠道
     *
     * @param request 渠道配置（含敏感凭据，落库前加密）
     */
    void create(ChannelConfigDTO request);

    /**
     * 更新通知渠道
     *
     * @param id      渠道 ID
     * @param request 渠道配置（含敏感凭据，落库前加密）
     */
    void update(Long id, ChannelConfigDTO request);

    /**
     * 删除通知渠道
     *
     * @param id 渠道 ID
     */
    void delete(Long id);

    /**
     * 测试渠道连接
     *
     * @param id 渠道 ID
     * @return 测试结果描述（成功或失败原因）
     */
    String testConnection(Long id);

    /**
     * 启用/禁用渠道
     *
     * @param id      渠道 ID
     * @param enabled 启停状态（1=启用，0=禁用）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    void toggle(Long id, Integer enabled);
}