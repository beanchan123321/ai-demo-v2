package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.dto.ChannelConfigDTO;
import com.aidemo.api.monitor.entity.NotificationChannel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 通知渠道 Mapper 接口
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 Javadoc 补齐 / S103 长行拆分
@Mapper
public interface NotificationChannelMapper {

    /**
     * 根据 ID 查询
     *
     * @param id 渠道 ID
     * @return 渠道记录；不存在时返回 null
     */
    NotificationChannel selectById(@Param("id") Long id);

    /**
     * 查询启用的邮箱渠道，供 MCP 与告警发送共用
     *
     * @return 启用的邮箱渠道；不存在时返回 null
     */
    NotificationChannel selectEnabledEmailChannel();

    /**
     * 查询启用且具备发送角色（channelRole=SEND）的邮箱渠道，告警发送用；
     * 未配置 channelRole 的旧渠道按 smtpHost 存在兜底
     *
     * @return 符合条件的发送渠道；不存在时返回 null
     */
    NotificationChannel selectEnabledEmailSendChannel();

    /**
     * 分页查询（name 模糊匹配，type 精确匹配，channelRole 按发送/接收角色过滤）
     *
     * @param name        渠道名称模糊关键字（可空）
     * @param type        渠道类型过滤（可空）
     * @param channelRole 角色过滤：SEND 匹配发送角色，其余按接收角色过滤（可空）
     * @param offset      分页起始偏移
     * @param limit       每页条数
     * @return 当前页渠道列表
     */
    List<NotificationChannel> selectPage(@Param("name") String name, @Param("type") String type,
                                          @Param("channelRole") String channelRole,
                                          @Param("offset") int offset, @Param("limit") int limit);

    /**
     * 查询总数（过滤条件与分页查询一致）
     *
     * @param name        渠道名称模糊关键字（可空）
     * @param type        渠道类型过滤（可空）
     * @param channelRole 角色过滤：SEND 匹配发送角色，其余按接收角色过滤（可空）
     * @return 满足条件的渠道总数
     */
    Integer selectCount(@Param("name") String name, @Param("type") String type,
                        @Param("channelRole") String channelRole);

    /**
     * 插入
     *
     * @param channel 渠道实体
     * @return 影响行数（1=成功）
     */
    int insert(NotificationChannel channel);

    /**
     * 更新
     *
     * @param channel 渠道实体（含主键 ID）
     * @return 影响行数
     */
    int update(NotificationChannel channel);

    /**
     * 物理删除
     *
     * @param id 渠道 ID
     * @return 影响行数
     */
    int delete(@Param("id") Long id);

    /**
     * 启用/禁用
     *
     * @param id      渠道 ID
     * @param enabled 启停状态（1=启用，0=禁用）
     * @return 影响行数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int toggleEnabled(@Param("id") Long id, @Param("enabled") Integer enabled);

    /**
     * 仅更新 config，且要求旧值未变（用于明文凭据加密迁移，多实例幂等）
     *
     * @param id        渠道 ID
     * @param config    新配置 JSON
     * @param oldConfig 期望的旧配置值（CAST 后字符串比较；null 表示旧值为 NULL）
     * @return 影响行数（0=旧值已被其他实例更新）
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    int updateConfigIfUnchanged(@Param("id") Long id,
                                @Param("config") String config,
                                @Param("oldConfig") String oldConfig);
}