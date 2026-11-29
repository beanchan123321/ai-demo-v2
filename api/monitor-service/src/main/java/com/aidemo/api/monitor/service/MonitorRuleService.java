//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc 补齐
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.common.result.PageResult;

/**
 * 监控规则服务接口
 */
public interface MonitorRuleService {

    /**
     * 分页查询监控规则
     *
     * @param request 分页与过滤条件（keyword 模糊/alertType/enabled 过滤）
     * @return 分页结果
     */
    PageResult<MonitorRule> page(MonitorRuleRequest request);

    /**
     * 根据 ID 获取规则详情
     *
     * @param id 规则 ID
     * @return 规则详情；不存在时返回 null
     */
    MonitorRule getById(Long id);

    /**
     * 创建监控规则
     *
     * @param request 规则配置
     */
    void create(MonitorRuleRequest request);

    /**
     * 更新监控规则
     *
     * @param id      规则 ID
     * @param request 规则配置（系统预置规则不允许修改告警类型）
     */
    void update(Long id, MonitorRuleRequest request);

    /**
     * 删除规则（逻辑删除）
     *
     * @param id 规则 ID（系统预置规则不允许删除）
     */
    void delete(Long id);

    /**
     * 启用/禁用规则
     *
     * @param id      规则 ID
     * @param enabled true=启用，false=禁用
     */
    void toggleEnabled(Long id, Boolean enabled);

    /**
     * 重置规则通知统计次数
     *
     * @param id 规则 ID
     */
    void resetNotificationCount(Long id);
}