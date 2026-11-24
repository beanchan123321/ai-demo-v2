//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S135 调度循环跳过守卫提取；S1192 TRIGGERED/EMAIL 常量化；S1144/S1172/S1135/S125/S3400 删除无引用的 performAiAnalysis 死桩（依赖的 ai-agent 服务已下线）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MetricData;
import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.entity.MonitorLog;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.MonitorAlertEventMapper;
import com.aidemo.api.monitor.mapper.MonitorLogMapper;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 监控规则定时调度服务
 * <p>基于 Spring Scheduling 实现 Cron 表达式驱动的周期性监控执行</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchedulerService {

    /** 规则执行结果状态（S1192 常量化） */
    private static final String STATUS_TRIGGERED = "TRIGGERED";

    /** 告警方式：邮件（S1192 常量化；默认兜底方式） */
    private static final String METHOD_EMAIL = "EMAIL";

    /** 规则运行锁租约：必须大于单次执行耗时（含数据集查询与外部通知） */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private static final java.time.Duration RULE_RUN_LEASE = java.time.Duration.ofMinutes(5);

    private final MonitorRuleMapper monitorRuleMapper;
    private final MonitorLogMapper monitorLogMapper;
    private final MetricCollectorService metricCollector;
    private final ThresholdEvaluatorService thresholdEvaluator;
    private final NotificationService notificationService;
    private final NotificationChannelMapper notificationChannelMapper;
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警事件写入）
    private final MonitorAlertEventMapper alertEventMapper;
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（多节点部署下的规则执行互斥）
    private final RuleExecutionLock ruleExecutionLock;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    /** 本节点是否参与定时调度：多机部署时可用 MONITOR_SCHEDULER_ENABLED=false 关掉多余节点的调度 */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    @org.springframework.beans.factory.annotation.Value("${monitor.scheduler.enabled:true}")
    private boolean schedulerEnabled;
    
    /**
     * 定时执行所有启用的监控规则
     *
     * @param cronExpression Cron 表达式 (可从配置文件读取)
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（调度频率接入 monitor.scheduler.cron 配置，默认每分钟）
    @Scheduled(cron = "${monitor.scheduler.cron:0 * * * * ?}")
    public void executeAllRules() {
        //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（支持按节点关闭调度：多机部署时只让主节点跑）
        if (!schedulerEnabled) {
            log.debug("[executeAllRules] 本节点定时调度已关闭（monitor.scheduler.enabled=false），跳过");
            return;
        }

        log.info("[executeAllRules] === 开始执行监控任务，node={} ===", ruleExecutionLock.node());
        
        long startTime = System.currentTimeMillis();
        
        try {
            // 1. 查询所有启用的规则
            List<MonitorRule> enabledRules = getEnabledRules();
            
            if (enabledRules.isEmpty()) {
                log.info("[executeAllRules] 无启用中的监控规则");
                return;
            }
            
            log.info("[executeAllRules] 待执行规则数：{}", enabledRules.size());
            
            // 2. 依次执行每条规则
            for (MonitorRule rule : enabledRules) {
                if (!tryAcquireForExecution(rule)) {
                    continue;
                }
                executeRule(rule);
            }
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("[executeAllRules] === 执行完成，总耗时：{}ms ===", duration);
            
        } catch (Exception e) {
            log.error("[executeAllRules] 执行异常：{}", e.getMessage(), e);
        }
    }
    
    /** Cron 未命中 / 分钟槽位被其他节点占用（集群分钟幂等，避免重复采集与重复告警）均跳过本次执行 */
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S135：两段跳过守卫合并提取（判定顺序与日志不变）
    private boolean tryAcquireForExecution(MonitorRule rule) {
        if (!matchesCurrentSchedule(rule.getCronExpression())) {
            return false;
        }
        if (!ruleExecutionLock.tryAcquireMinuteSlot(rule.getId())) {
            log.info("[executeAllRules] 本分钟已由其他节点执行，跳过：ruleId={}, name={}",
                    rule.getId(), rule.getName());
            return false;
        }
        return true;
    }

    /**
     * 每日零点清零告警通知次数
     * <p>notification_limit 的语义是"抑制告警风暴"，原先计数只增不减，规则发满 N 次后永久静默，
     * 表现为"规则还在触发告警，但再也收不到任何通知"。这里按自然日重置，保留抑制能力又不会永久失聪。</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    @Scheduled(cron = "${monitor.notification.count-reset-cron:0 5 0 * * ?}")
    public void resetDailyNotificationCounts() {
        if (!schedulerEnabled) {
            return;
        }
        try {
            int rows = monitorRuleMapper.resetAllNotificationCounts();
            log.info("[resetDailyNotificationCounts] 每日通知次数清零完成，影响规则数={}", rows);
        } catch (Exception e) {
            log.error("[resetDailyNotificationCounts] 每日通知次数清零失败：{}", e.getMessage(), e);
        }
    }

    /**
     * 获取所有启用的监控规则
     */
    private List<MonitorRule> getEnabledRules() {
        return monitorRuleMapper.selectEnabledRules();
    }
    
    /**
     * 执行单条监控规则
     */
    private boolean matchesCurrentSchedule(String cron) {
        if (cron == null || cron.isBlank()) return false;
        String[] p = cron.trim().split("\\s+");
        if (p.length == 6) {
            return matchesCron(p, LocalDateTime.now(TimeZones.CN));
        }
        return false;
    }

    /**
     * 判断时间是否命中 6 位 Cron（忽略秒字段，避免调度线程在 59 秒附近触发导致错过第 0 秒）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private boolean matchesCron(String[] p, LocalDateTime time) {
        return matches(p[1], time.getMinute())
                && matches(p[2], time.getHour()) && matches(p[3], time.getDayOfMonth())
                && matches(p[4], time.getMonthValue()) && matches(p[5], time.getDayOfWeek().getValue());
    }

    /**
     * 计算规则的下次执行时间（按分钟粒度向前探测，最多探测一年）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（next_run_time 此前从未写入，恒为 null）
    private LocalDateTime calculateNextRunTime(String cron) {
        if (cron == null || cron.isBlank()) return null;
        String[] p = cron.trim().split("\\s+");
        if (p.length != 6) return null;
        LocalDateTime t = LocalDateTime.now(TimeZones.CN).withSecond(0).withNano(0).plusMinutes(1);
        int maxProbeMinutes = 366 * 24 * 60;
        for (int i = 0; i < maxProbeMinutes; i++) {
            if (matchesCron(p, t)) return t;
            t = t.plusMinutes(1);
        }
        return null;
    }

    private boolean matches(String expr, int value) {
        if ("*".equals(expr) || "?".equals(expr)) return true;
        if (expr.startsWith("*/")) return value % Integer.parseInt(expr.substring(2)) == 0;
        if (expr.contains("/")) {
            String[] x = expr.split("/");
            return value >= Integer.parseInt(x[0]) && (value - Integer.parseInt(x[0])) % Integer.parseInt(x[1]) == 0;
        }
        return Integer.parseInt(expr) == value;
    }

    public void executeNow(Long ruleId) {
        MonitorRule rule = monitorRuleMapper.selectById(ruleId);
        if (rule == null) throw new IllegalArgumentException("监控规则不存在");
        //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（同一规则正在执行时直接提示，不再并发跑两遍）
        if (!executeRule(rule)) {
            throw new IllegalArgumentException("规则正在执行中，请稍后再试");
        }
    }

    /**
     * 执行单条规则（带集群运行锁，定时与手动共用）
     *
     * @return false 表示该规则正被其他节点或线程执行，本次已跳过
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private boolean executeRule(MonitorRule rule) {
        String token = ruleExecutionLock.tryLockRunning(rule.getId(), RULE_RUN_LEASE);
        if (token == null) {
            log.warn("[executeRule] 规则正在执行中，跳过本次：id={}, name={}", rule.getId(), rule.getName());
            return false;
        }
        try {
            doExecuteRule(rule);
            return true;
        } finally {
            ruleExecutionLock.unlockRunning(rule.getId(), token);
        }
    }

    private void doExecuteRule(MonitorRule rule) {
        log.info("[executeRule] 开始执行规则：id={}, name={}", rule.getId(), rule.getName());

        long ruleStartTime = System.currentTimeMillis();

        try {
            // 1. 设置执行状态
            rule.setStatus(1); // 执行中
            updateRuleStatus(rule);

            // 2. 采集指标数据（全部指标；SYSTEM 类规则走系统指标聚合支路）
            //@AI-GEN:2026-10-22 [CHG] by [GLM] CHB（按数据集 ID + 执行用户取数）
            List<MetricData> metrics = metricCollector.collectMetrics(
                new MetricCollectorService.CollectContext(
                    rule.getId(),
                    rule.getDatasourceId(),
                    rule.getDatasetId(),
                    rule.getDatasetTableName(),
                    rule.getExecUserId()
                ),
                rule.getMetricFields(),
                rule.getAlertType() //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（SYSTEM 评估支路）
            );

            if (metrics == null || metrics.isEmpty()) {
                log.warn("[executeRule] 未采集到指标数据：ruleId={}", rule.getId());
                rule.setLastRunTime(LocalDateTime.now(TimeZones.CN));
                createLog(rule, "ERROR", null, "未采集到指标数据");
                return;
            }

            // 3. 逐条件评估阈值（任一命中即触发，详情记录命中条件）
            ThresholdEvaluatorService.EvalResult evalResult =
                    thresholdEvaluator.evaluateDetail(rule.getMetricFields(), metrics);
            String status = evalResult.getStatus();

            if (STATUS_TRIGGERED.equals(status)) {
                // 4. 触发告警
                handleAlertTrigger(rule, evalResult);
            } else {
                log.debug("[executeRule] 无告警触发：ruleId={}, 指标数={}", rule.getId(), metrics.size());
            }

            // 5. 记录日志
            int durationMs = (int) (System.currentTimeMillis() - ruleStartTime);
            rule.setLastRunTime(LocalDateTime.now(TimeZones.CN));
            createLog(rule, STATUS_TRIGGERED.equals(status) ? STATUS_TRIGGERED : "NORMAL", durationMs,
                    STATUS_TRIGGERED.equals(status)
                            ? "指标 " + evalResult.getMetricName() + " 值 " + evalResult.getTriggerValue()
                                + " " + evalResult.getOperator() + " " + evalResult.getExpectedValue() + " 命中告警条件"
                            : "指标值未命中告警条件");

            log.info("[executeRule] 执行成功：ruleId={}, result={}, 耗时={}ms", rule.getId(), status, durationMs);

            // 6. 执行成功清零错误计数
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（error_count 此前从不维护）
            monitorRuleMapper.resetErrorCount(rule.getId());

        } catch (Exception e) {
            log.error("[executeRule] 执行失败：ruleId={}, error={}", rule.getId(), e.getMessage(), e);
            createLog(rule, "ERROR", 0, e.getMessage());
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（error_count 此前从不累加）
            monitorRuleMapper.incrementErrorCount(rule.getId());
            try {
                notificationService.recordExecutionError(rule, getRuleReceiveChannels(rule), e.getMessage());
            } catch (Exception notifyError) {
                log.error("[executeRule] 异常通知历史写入失败：ruleId={}, error={}", rule.getId(), notifyError.getMessage(), notifyError);
            }
        } finally {
            // 7. 更新状态为空闲，并回写下一次执行时间
            rule.setStatus(0); // 空闲
            rule.setNextRunTime(calculateNextRunTime(rule.getCronExpression())); //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
            updateRuleStatus(rule);
        }
    }

    /**
     * 处理告警触发事件（需求 5.9 告警管理：触发即生成告警事件，再按告警方式分发）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（事件优先链路：先落告警事件，再分发邮箱/站内通知）
    private void handleAlertTrigger(MonitorRule rule, ThresholdEvaluatorService.EvalResult evalResult) {
        log.info("[handleAlertTrigger] 告警已触发：ruleId={}, metricName={}, value={}",
                rule.getId(), evalResult.getMetricName(), evalResult.getTriggerValue());

        // 1. 构建通知内容
        String content = buildNotificationContent(rule, evalResult);

        // 2. 解析告警方式（旧数据为空时按邮箱兜底，保持原有行为）
        List<String> methods = parseAlertMethods(rule.getAlertMethods());
        boolean sendEmail = methods.contains(METHOD_EMAIL);
        boolean hasSiteMethod = methods.contains("SITE_POPUP") || methods.contains("SITE_GLOBAL");

        // 3. 告警事件：只要条件命中就必须落库（审计与排障的唯一事实来源）。
        //    站内提醒（未读队列/弹窗/横幅）仍由 alert_methods 决定，前端按 alertMethods 过滤，
        //    因此「只勾了邮件」的规则不会再出现"邮件挂了就彻底没有痕迹"。
        //@AI-GEN:2026-10-22 [CHG] by CHB 事件无条件落库，替代原先 hasSiteMethod 才落库
        MonitorAlertEvent event = new MonitorAlertEvent();
        event.setId(IdUtil.nextId());
        event.setRuleId(rule.getId());
        event.setRuleName(rule.getName());
        event.setAlertType(rule.getAlertType() != null ? rule.getAlertType() : "DATASET");
        event.setMetricName(evalResult.getMetricName());
        event.setMetricField(evalResult.getMetricField());
        event.setOperator(evalResult.getOperator());
        event.setTriggerValue(evalResult.getTriggerValue());
        event.setExpectedValue(evalResult.getExpectedValue());
        event.setAlertMethods(rule.getAlertMethods());
        event.setAlertPosition(rule.getAlertPosition());
        event.setAlertLevel(rule.getAlertLevel());
        event.setNotificationContent(content);
        // 未勾选站内方式的规则直接把事件标记为已读，避免污染站内未读角标
        event.setSiteRead(hasSiteMethod ? 0 : 1);
        if (!hasSiteMethod) {
            event.setSiteReadTime(LocalDateTime.now(TimeZones.CN));
        }
        event.setTriggerTime(LocalDateTime.now(TimeZones.CN));
        alertEventMapper.insert(event);
        Long eventId = event.getId();
        log.info("[handleAlertTrigger] 告警事件已生成：eventId={}, ruleId={}, methods={}", eventId, rule.getId(), methods);

        // 4. 邮件通知：沿用现有接收渠道体系，通知历史挂事件 ID
        if (!sendEmail) {
            return;
        }
        List<NotificationChannel> channels = getRuleReceiveChannels(rule);
        if (channels.isEmpty()) {
            log.warn("[handleAlertTrigger] 无启用的通知渠道：ruleId={}", rule.getId());
            alertEventMapper.appendNotificationNote(eventId, "通知未发送：规则未绑定可用的邮件接收渠道");
            return;
        }
        NotificationService.SendOutcome outcome = notificationService.sendNotification(
                rule, channels, evalResult, content, null, eventId);
        if (outcome.sent()) {
            // 只有实际生成通知历史后才增加一次告警通知次数；达到上限时不增加。
            monitorRuleMapper.incrementNotificationCount(rule.getId());
        } else if (outcome.reason() != null) {
            // 发送失败/被抑制：把原因写回告警事件，页面详情一眼可见
            alertEventMapper.appendNotificationNote(eventId, "通知未送达：" + outcome.reason());
        }
    }

    /**
     * 解析规则告警方式，空值按邮箱兜底
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private List<String> parseAlertMethods(String alertMethods) {
        if (alertMethods == null || alertMethods.isBlank()) {
            return List.of(METHOD_EMAIL);
        }
        try {
            var node = objectMapper.readTree(alertMethods);
            if (node.isArray() && !node.isEmpty()) {
                List<String> methods = new ArrayList<>();
                node.forEach(item -> methods.add(item.asText()));
                return methods;
            }
        } catch (Exception e) {
            log.warn("[parseAlertMethods] 告警方式配置格式无效：{}", alertMethods);
        }
        return List.of(METHOD_EMAIL);
    }
    
    /**
     * 构建通知内容
     */
    private String buildNotificationContent(MonitorRule rule, ThresholdEvaluatorService.EvalResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("【AI Demo 监控告警】\n\n");
        sb.append("规则名称：").append(rule.getName()).append("\n");
        sb.append("指标名称：").append(result.getMetricName()).append("\n");
        sb.append("指标字段：").append(result.getMetricField()).append("\n");
        sb.append("运算符：").append(result.getOperator()).append("\n");
        sb.append("阈值：").append(result.getExpectedValue()).append("\n");
        sb.append("实际值：").append(result.getTriggerValue()).append("\n\n");
        
        // 添加时间信息
        sb.append("检测时间：").append(LocalDateTime.now(TimeZones.CN)).append("\n");
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警等级取规则配置，替换硬编码的"告警级别：高"）
        sb.append("告警级别：").append(levelText(rule.getAlertLevel())).append("\n");

        return sb.toString();
    }

    /**
     * 告警等级中文文案
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    static String levelText(String level) {
        return switch (level == null ? "" : level.toUpperCase()) {
            case "HIGH" -> "紧急";
            case "LOW" -> "一般";
            default -> "重要";
        };
    }
    
    /**
     * 获取所有启用的通知渠道
     */
    private List<NotificationChannel> getRuleReceiveChannels(MonitorRule rule) {
        List<NotificationChannel> all = notificationChannelMapper.selectPage(null, null, null, 0, 1000);
        if (all == null || rule.getChannelIds() == null || rule.getChannelIds().isBlank()) return new ArrayList<>();
        try {
            Set<String> ids = new LinkedHashSet<>();
            var node = objectMapper.readTree(rule.getChannelIds());
            if (node.isArray()) node.forEach(item -> ids.add(item.asText()));
            return all.stream().filter(channel -> Integer.valueOf(1).equals(channel.getEnabled()))
                    .filter(channel -> ids.contains(String.valueOf(channel.getId())))
                    .filter(this::isReceiveChannel).toList();
        } catch (Exception e) {
            log.warn("[getRuleReceiveChannels] 规则渠道绑定格式无效，ruleId={}", rule.getId());
            return new ArrayList<>();
        }
    }

    private boolean isReceiveChannel(NotificationChannel channel) {
        //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM_MESSAGE 渠道天然是接收向渠道，无需 channelRole）
        if ("SYSTEM_MESSAGE".equalsIgnoreCase(channel.getType())) return true;
        if (!METHOD_EMAIL.equalsIgnoreCase(channel.getType())) return false;
        try {
            Map<?, ?> config = objectMapper.readValue(channel.getConfig(), Map.class);
            return "RECEIVE".equalsIgnoreCase(String.valueOf(config.get("channelRole")))
                    || config.containsKey("toEmails") || config.containsKey("toEmail");
        } catch (Exception e) {
            return false;
        }
    }
    
    /**
     * 更新规则状态
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（同时回写 next_run_time）
    private void updateRuleStatus(MonitorRule rule) {
        monitorRuleMapper.updateExecutionState(rule.getId(),
                rule.getLastRunTime() == null ? LocalDateTime.now(TimeZones.CN) : rule.getLastRunTime(),
                rule.getStatus(), rule.getNextRunTime());
    }
    
    /**
     * 创建监控日志
     */
    private void createLog(MonitorRule rule, String status, Integer durationMs, String errorMessage) {
        MonitorLog logEntry = new MonitorLog();
        logEntry.setId(System.currentTimeMillis() * 1000 + ThreadLocalRandom.current().nextInt(1000));
        logEntry.setRuleId(rule.getId());
        logEntry.setRuleName(rule.getName());
        logEntry.setRunTime(LocalDateTime.now(TimeZones.CN));
        logEntry.setStatus(status);
        logEntry.setDurationMs(durationMs);
        logEntry.setCollectedValue(status);
        logEntry.setErrorMessage(errorMessage);
        
        monitorLogMapper.insert(logEntry);
    }
}
