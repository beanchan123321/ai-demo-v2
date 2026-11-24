package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.entity.MonitorRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 监控规则 Mapper 接口
 */
@Mapper
public interface MonitorRuleMapper {
    
    /**
     * 根据 ID 查询
     */
    MonitorRule selectById(@Param("id") Long id);

    /**
     * 按系统预置规则编码查询（系统级告警按编码路由，如 DLQ_DEAD_LETTER）
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    MonitorRule selectByRuleCode(@Param("ruleCode") String ruleCode);

    /**
     * 按名称精确查询（名称唯一性校验用，排除逻辑删除）。
     * 替代旧 findByName 复用 selectPage 的 LIKE 模糊匹配——"测试"会被"测试123"误挡成重名。
     */
    //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题56）
    MonitorRule selectByName(@Param("name") String name);
    
    /**
     * 分页查询（排除逻辑删除；keyword 匹配名称/描述，alertType 按类型过滤）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 keyword/alertType 查询条件）
    List<MonitorRule> selectPage(@Param("name") String name, @Param("keyword") String keyword,
                                  @Param("alertType") String alertType, @Param("enabled") Integer enabled,
                                  @Param("offset") int offset, @Param("limit") int limit);

    /**
     * 查询总数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 keyword/alertType 查询条件）
    Integer selectCount(@Param("name") String name, @Param("keyword") String keyword,
                        @Param("alertType") String alertType, @Param("enabled") Integer enabled);

    List<MonitorRule> selectEnabledRules();
    
    /**
     * 插入
     */
    int insert(MonitorRule rule);
    
    /**
     * 更新
     */
    int update(MonitorRule rule);
    
    /**
     * 逻辑删除
     */
    int delete(@Param("id") Long id);
    
    /**
     * 启用/禁用
     */
    int toggleEnabled(@Param("id") Long id, @Param("enabled") Integer enabled);

    int resetNotificationCount(@Param("id") Long id);

    /**
     * 更新执行状态（含下次执行时间回写）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 nextRunTime 参数）
    int updateExecutionState(@Param("id") Long id, @Param("lastRunTime") java.time.LocalDateTime lastRunTime, @Param("status") Integer status, @Param("nextRunTime") java.time.LocalDateTime nextRunTime);

    int incrementNotificationCount(@Param("id") Long id);

    /**
     * 清零全部规则的告警通知次数（每日定时调用）
     * <p>通知上限语义是"抑制告警风暴"，不应让规则发满 N 次后永久静默。</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    int resetAllNotificationCounts();

    /**
     * 错误次数累加
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int incrementErrorCount(@Param("id") Long id);

    /**
     * 错误次数清零
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int resetErrorCount(@Param("id") Long id);
}
