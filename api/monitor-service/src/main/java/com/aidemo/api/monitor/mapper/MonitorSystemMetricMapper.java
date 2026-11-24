//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.entity.MonitorSystemMetric;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 系统指标 Mapper 接口
 */
@Mapper
public interface MonitorSystemMetricMapper {

    /** 插入单条指标 */
    int insert(MonitorSystemMetric metric);

    /** 批量插入指标 */
    int insertBatch(@Param("list") List<MonitorSystemMetric> metrics);

    /**
     * 按指标键聚合查询（时间窗内的 count/avg/max）
     * 返回 Map：metricValue=聚合值，cnt=样本数
     */
    Map<String, Object> aggregate(@Param("metricKey") String metricKey,
                                  @Param("datasourceId") Long datasourceId,
                                  @Param("aggFunc") String aggFunc,
                                  @Param("startTime") LocalDateTime startTime,
                                  @Param("endTime") LocalDateTime endTime);

    /** 清理指定时间之前的指标数据（时序表容量控制） */
    int purgeBefore(@Param("before") LocalDateTime before);
}
