//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 系统消息 Mapper（所有查询都以 user_id 为第一条件，保证每人只能看到自己的消息）
 */
@Mapper
public interface SysMessageMapper {

    /** 分页查询当前用户消息（可按已读/类型/关联类型过滤，可只看未过期） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 参数打包 */
    List<SysMessage> selectPage(@Param("f") com.aidemo.api.admin.vo.SysMessagePageFilter f,
                                @Param("offset") int offset,
                                @Param("limit") int limit);

    /** 当前用户消息总数（同上过滤条件） */
    Integer selectCount(@Param("f") com.aidemo.api.admin.vo.SysMessagePageFilter f); //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 参数打包

    /** 当前用户未读数（顶部角标轮询） */
    Integer countUnread(@Param("userId") Long userId);

    /** 按 ID 查（带 userId 校验归属，防止越权读取他人消息） */
    SysMessage selectByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);

    /** 标记单条已读（只影响自己的消息） */
    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    /** 当前用户全部标记已读 */
    int markAllRead(@Param("userId") Long userId);

    // @AI-GEN:2026-10-27 [NEW] by [GLM] wenzhenjian 终端告警 → 系统消息写入（RocketMQ 消费侧）
    /** 幂等检查：同告警(refId)同用户已存在的消息数 */
    int countByRefIdAndUser(@Param("refId") String refId, @Param("userId") Long userId);

    /**
     * 幂等检查（带时间窗）：同关联对象(refType+refId)同用户在最近 minutes 分钟内的消息数。
     * 重启站内信的 refId 复用终端ID，需要时间窗判重，避免一条历史消息永久拦截该终端后续重启通知。
     *
     * @AI-GEN:2026-10-30 [NEW] by [GLM] wenzhenjian
     */
    int countRecentByRefAndUser(@Param("refType") String refType,
                                @Param("refId") String refId,
                                @Param("userId") Long userId,
                                @Param("minutes") int minutes);

    /** 按事件ID + 用户判重：重启消息重投时避免重复写入 */
    int countByEventIdAndUser(@Param("eventId") String eventId,
                              @Param("userId") Long userId);

    /**
     * 幂等检查（按有效期）：同关联对象(refType+refId)同用户且 expire_time 未过期的消息数。
     * 重启站内信的有效期即「重启时效性」，过期后允许同一终端产生新的重启消息。
     */
    int countActiveByRefAndUser(@Param("refType") String refType,
                                @Param("refId") String refId,
                                @Param("userId") Long userId);

    /** 按 ID 列表物理删除当前用户的消息（行内单条删除即列表只有一个元素），返回实际删除条数 */
    int deleteByIdsAndUser(@Param("userId") Long userId, @Param("ids") List<Long> ids);

    /** 清空当前用户的全部消息（忽略列表页筛选条件），返回实际删除条数 */
    int deleteAllByUser(@Param("userId") Long userId);

    /** 写入一条系统消息（内部消费用，如终端告警事件落"我的消息"） */
    int insertMessage(SysMessage message);

    /**
     * 批量写入系统消息（消费端微批）：INSERT IGNORE + 唯一索引 (dedup_key,user_id) 保证幂等。
     * @AI-GEN:2026-11-16 [NEW] by [GLM] ZR
     */
    int insertBatchIgnore(@Param("list") List<SysMessage> list);
}
