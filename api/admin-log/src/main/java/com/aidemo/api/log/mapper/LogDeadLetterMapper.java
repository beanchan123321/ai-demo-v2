//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.log.mapper;

import com.aidemo.api.log.entity.LogDeadLetter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 日志死信 Mapper
 */
@Mapper
public interface LogDeadLetterMapper {

    /**
     * 插入死信记录
     */
    int insert(LogDeadLetter deadLetter);

    /**
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 分页拉取待重放死信（replay_time IS NULL，排除确定性失败的 poison 消息）
     */
    List<LogDeadLetter> selectPending(@Param("consumerGroup") String consumerGroup,
                                      @Param("startTime") LocalDateTime startTime,
                                      @Param("limit") int limit);

    /**
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 标记单条重放结果（重投成功后调用；失败不标记，可再次重放）
     */
    int markReplayed(@Param("id") Long id, @Param("replayResult") String replayResult,
                     @Param("replayTime") LocalDateTime replayTime);
}
