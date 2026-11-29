//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc 补齐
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

    /**
     * 插入单条指标
     *
     * @param metric 指标实体
     * @return 影响行数（1=成功）
     */
    int insert(MonitorSystemMetric metric);

    /**
     * 批量插入指标
     *
     * @param metrics 指标实体列表
     * @return 影响行数（插入条数）
     */
    int insertBatch(@Param("list") List<MonitorSystemMetric> metrics);

    /**
     * 按指标键聚合查询（时间窗内的 count/avg/max）
     * 返回 Map：metricValue=聚合值，cnt=样本数
     *
     * @param metricKey    指标键
     * @param datasourceId 数据源 ID 过滤（可空=全部数据源）
     * @param aggFunc      聚合函数（COUNT/AVG/MAX）
     * @param startTime    窗口开始时间
     * @param endTime      窗口结束时间
     * @return 聚合结果（metricValue/cnt）；无样本时字段为空
     */
    Map<String, Object> aggregate(@Param("metricKey") String metricKey,
                                  @Param("datasourceId") Long datasourceId,
                                  @Param("aggFunc") String aggFunc,
                                  @Param("startTime") LocalDateTime startTime,
                                  @Param("endTime") LocalDateTime endTime);

    /**
     * 清理指定时间之前的指标数据（时序表容量控制）
     *
     * @param before 清理该时间点之前的数据
     * @return 删除行数
     */
    int purgeBefore(@Param("before") LocalDateTime before);
}