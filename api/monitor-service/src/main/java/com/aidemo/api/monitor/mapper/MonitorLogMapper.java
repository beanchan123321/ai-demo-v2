//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc 补齐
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
     *
     * @param log 执行日志实体
     * @return 影响行数（1=成功）
     */
    int insert(MonitorLog log);

    /**
     * 查询规则的历史执行记录（无分页，全量返回）
     *
     * @param ruleId    规则 ID
     * @param startTime 开始时间（可空，含边界）
     * @param endTime   结束时间（可空，含边界）
     * @return 该规则时间窗内的执行记录列表
     */
    List<MonitorLog> selectByRuleId(@Param("ruleId") Long ruleId,
                                     @Param("startTime") LocalDateTime startTime,
                                     @Param("endTime") LocalDateTime endTime);

    /**
     * 分页查询规则的历史执行记录
     *
     * @param ruleId    规则 ID
     * @param startTime 开始时间（可空，含边界）
     * @param endTime   结束时间（可空，含边界）
     * @param offset    分页起始偏移
     * @param limit     每页条数
     * @return 当前页执行记录列表
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<MonitorLog> selectByRuleIdPage(@Param("ruleId") Long ruleId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    /**
     * 查询规则执行记录总数（有界：最多数 countLimit 行）
     *
     * @param ruleId     规则 ID
     * @param startTime  开始时间（可空，含边界）
     * @param endTime    结束时间（可空，含边界）
     * @param countLimit 计数上限
     * @return 满足条件的记录总数（最多统计 countLimit 行）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB（countLimit 有界计数）
    Long countByRuleId(@Param("ruleId") Long ruleId,
                       @Param("startTime") LocalDateTime startTime,
                       @Param("endTime") LocalDateTime endTime,
                       @Param("countLimit") int countLimit);
}