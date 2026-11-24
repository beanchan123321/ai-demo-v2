package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.dto.ChannelConfigDTO;
import com.aidemo.api.monitor.entity.NotificationChannel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 通知渠道 Mapper 接口
 */
@Mapper
public interface NotificationChannelMapper {
    
    /**
     * 根据 ID 查询
     */
    NotificationChannel selectById(@Param("id") Long id);

    /** 查询启用的邮箱渠道，供 MCP 与告警发送共用 */
    NotificationChannel selectEnabledEmailChannel();

    NotificationChannel selectEnabledEmailSendChannel();
    
    /**
     * 分页查询
     */
    List<NotificationChannel> selectPage(@Param("name") String name, @Param("type") String type, @Param("channelRole") String channelRole,
                                          @Param("offset") int offset, @Param("limit") int limit);
    
    /**
     * 查询总数
     */
    Integer selectCount(@Param("name") String name, @Param("type") String type, @Param("channelRole") String channelRole);
    
    /**
     * 插入
     */
    int insert(NotificationChannel channel);
    
    /**
     * 更新
     */
    int update(NotificationChannel channel);
    
    /**
     * 逻辑删除
     */
    int delete(@Param("id") Long id);

    /**
     * 启用/禁用
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int toggleEnabled(@Param("id") Long id, @Param("enabled") Integer enabled);

    /**
     * 仅更新 config，且要求旧值未变（用于明文凭据加密迁移，多实例幂等）
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    int updateConfigIfUnchanged(@Param("id") Long id,
                                @Param("config") String config,
                                @Param("oldConfig") String oldConfig);
}
