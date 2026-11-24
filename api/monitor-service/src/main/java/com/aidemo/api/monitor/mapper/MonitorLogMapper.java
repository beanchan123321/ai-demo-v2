package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.entity.MonitorLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 监控日志 Mapper 接口
 */
@Mapper
public interface MonitorLogMapper {
    
    /**
     * 插入日志
     */
    int insert(MonitorLog log);
    
    /**
     * 查询规则的历史执行记录
     */
    List<MonitorLog> selectByRuleId(@Param("ruleId") Long ruleId,
                                     @Param("startTime") LocalDateTime startTime,
                                     @Param("endTime") LocalDateTime endTime);

    /**
     * 分页查询规则的历史执行记录
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorLog> selectByRuleIdPage(@Param("ruleId") Long ruleId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    /**
     * 查询规则执行记录总数（有界：最多数 countLimit 行）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB（countLimit 有界计数）
    Long countByRuleId(@Param("ruleId") Long ruleId,
                       @Param("startTime") LocalDateTime startTime,
                       @Param("endTime") LocalDateTime endTime,
                       @Param("countLimit") int countLimit);
}
