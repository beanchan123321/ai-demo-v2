package com.aidemo.api.monitor.mapper;

import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.entity.MonitorRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 监控规则 Mapper 接口
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 Javadoc 补齐 / S103 长行拆分
@Mapper
public interface MonitorRuleMapper {

    /**
     * 根据 ID 查询
     *
     * @param id 规则 ID
     * @return 规则记录；不存在时返回 null
     */
    MonitorRule selectById(@Param("id") Long id);

    /**
     * 按系统预置规则编码查询（系统级告警按编码路由，如 DLQ_DEAD_LETTER）
     *
     * @param ruleCode 系统预置规则编码
     * @return 规则记录；不存在时返回 null
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    MonitorRule selectByRuleCode(@Param("ruleCode") String ruleCode);

    /**
     * 按名称精确查询（名称唯一性校验用，排除逻辑删除）。
     * 替代旧 findByName 复用 selectPage 的 LIKE 模糊匹配——"测试"会被"测试123"误挡成重名。
     *
     * @param name 规则名称（精确匹配）
     * @return 规则记录；不存在时返回 null
     */
    //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题56）
    MonitorRule selectByName(@Param("name") String name);

    /**
     * 分页查询（排除逻辑删除；keyword 匹配名称/描述，alertType 按类型过滤）
     *
     * @param name      规则名称精确过滤（可空）
     * @param keyword   名称/描述模糊关键字（可空）
     * @param alertType 告警类型过滤（可空）
     * @param enabled   启停状态过滤（可空）
     * @param offset    分页起始偏移
     * @param limit     每页条数
     * @return 当前页规则列表
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 keyword/alertType 查询条件）
    List<MonitorRule> selectPage(@Param("name") String name, @Param("keyword") String keyword,
                                  @Param("alertType") String alertType, @Param("enabled") Integer enabled,
                                  @Param("offset") int offset, @Param("limit") int limit);

    /**
     * 查询总数（过滤条件与分页查询一致）
     *
     * @param name      规则名称精确过滤（可空）
     * @param keyword   名称/描述模糊关键字（可空）
     * @param alertType 告警类型过滤（可空）
     * @param enabled   启停状态过滤（可空）
     * @return 满足条件的规则总数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 keyword/alertType 查询条件）
    Integer selectCount(@Param("name") String name, @Param("keyword") String keyword,
                        @Param("alertType") String alertType, @Param("enabled") Integer enabled);

    /**
     * 查询全部启用状态的规则（调度器拉取执行列表用）
     *
     * @return 启用中的规则列表
     */
    List<MonitorRule> selectEnabledRules();

    /**
     * 插入
     *
     * @param rule 规则实体
     * @return 影响行数（1=成功）
     */
    int insert(MonitorRule rule);

    /**
     * 更新
     *
     * @param rule 规则实体（含主键 ID）
     * @return 影响行数（1=成功）
     */
    int update(MonitorRule rule);

    /**
     * 逻辑删除
     *
     * @param id 规则 ID
     * @return 影响行数
     */
    int delete(@Param("id") Long id);

    /**
     * 启用/禁用
     *
     * @param id      规则 ID
     * @param enabled 启停状态（1=启用，0=禁用）
     * @return 影响行数
     */
    int toggleEnabled(@Param("id") Long id, @Param("enabled") Integer enabled);

    /**
     * 重置单条规则的告警通知计数
     *
     * @param id 规则 ID
     * @return 影响行数
     */
    int resetNotificationCount(@Param("id") Long id);

    /**
     * 更新执行状态（含下次执行时间回写）
     *
     * @param id          规则 ID
     * @param lastRunTime 本次执行时间
     * @param status      执行状态
     * @param nextRunTime 下次执行时间
     * @return 影响行数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 nextRunTime 参数）
    int updateExecutionState(@Param("id") Long id, @Param("lastRunTime") java.time.LocalDateTime lastRunTime,
                             @Param("status") Integer status,
                             @Param("nextRunTime") java.time.LocalDateTime nextRunTime);

    /**
     * 告警通知计数累加（规则触发成功后调用）
     *
     * @param id 规则 ID
     * @return 影响行数
     */
    int incrementNotificationCount(@Param("id") Long id);

    /**
     * 清零全部规则的告警通知次数（每日定时调用）
     * <p>通知上限语义是"抑制告警风暴"，不应让规则发满 N 次后永久静默。</p>
     *
     * @return 影响行数
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    int resetAllNotificationCounts();

    /**
     * 错误次数累加
     *
     * @param id 规则 ID
     * @return 影响行数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int incrementErrorCount(@Param("id") Long id);

    /**
     * 错误次数清零
     *
     * @param id 规则 ID
     * @return 影响行数
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    int resetErrorCount(@Param("id") Long id);
}