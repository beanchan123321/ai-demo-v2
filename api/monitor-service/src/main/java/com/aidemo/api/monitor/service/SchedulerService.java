//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S135 调度循环跳过守卫提取；
// S1192 TRIGGERED/EMAIL 常量化；
// S1144/S1172/S1135/S125/S3400 删除无引用的 performAiAnalysis 死桩（依赖的 ai-agent 服务已下线）
//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 整改：S1200 告警分发职责下沉 AlertDispatchService；S1067/S1142 Cron 匹配拆分；
// S109/S4248/S5867 Cron 解析常量化与 Pattern 预编译；S909/S121/S122/S1774/S864 语句与表达式整改（行为保持）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MetricData;
import com.aidemo.api.monitor.entity.MonitorLog;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.mapper.MonitorLogMapper;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.common.util.TimeZones;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * 监控规则定时调度服务
 * <p>基于 Spring Scheduling 实现 Cron 表达式驱动的周期性监控执行；告警事件落库与通知分发已下沉
 * 到 AlertDispatchService（S1200 依赖收敛）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchedulerService {

    /** 规则执行结果状态（S1192 常量化） */
    private static final String STATUS_TRIGGERED = "TRIGGERED";

    /** 规则运行锁租约：必须大于单次执行耗时（含数据集查询与外部通知） */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private static final java.time.Duration RULE_RUN_LEASE = java.time.Duration.ofMinutes(5);

    /** Cron 字段数（分 时 日 月 周 + 秒，秒字段忽略） */
    private static final int CRON_FIELD_COUNT = 6;

    /** Cron 字段索引：分 */
    private static final int CRON_MINUTE_INDEX = 1;

    /** Cron 字段索引：时 */
    private static final int CRON_HOUR_INDEX = 2;

    /** Cron 字段索引：日 */
    private static final int CRON_DAY_OF_MONTH_INDEX = 3;

    /** Cron 字段索引：月 */
    private static final int CRON_MONTH_INDEX = 4;

    /** Cron 字段索引：周 */
    private static final int CRON_DAY_OF_WEEK_INDEX = 5;

    /** Cron 字段空白分隔（预编译 + UNICODE_CHARACTER_CLASS，S4248/S5867） */
    private static final Pattern CRON_WHITESPACE_SPLIT =
            Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    /** 下次执行时间向前探测上限（分钟，约一年） */
    private static final int CRON_PROBE_MAX_MINUTES = 366 * 24 * 60;

    /** 监控日志 ID 毫秒基数（S109 常量化） */
    private static final long LOG_ID_MS_MULTIPLIER = 1000L;

    /** 监控日志 ID 随机后缀上界（S109 常量化） */
    private static final int LOG_ID_RANDOM_BOUND = 1000;

    private final MonitorRuleMapper monitorRuleMapper;
    private final MonitorLogMapper monitorLogMapper;
    private final MetricCollectorService metricCollector;
    private final ThresholdEvaluatorService thresholdEvaluator;
    //@AI-GEN:2026-11-29 [NEW] by [GLM] CHB（ADV-152 S1200：告警事件落库与通知分发下沉）
    private final AlertDispatchService alertDispatchService;
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（多节点部署下的规则执行互斥）
    private final RuleExecutionLock ruleExecutionLock;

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

            // 2. 依次执行每条规则（S909：continue 卫语句反转为 if 正向条件）
            for (MonitorRule rule : enabledRules) {
                if (tryAcquireForExecution(rule)) {
                    executeRule(rule);
                }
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
     * 判断当前时间是否命中规则 Cron（S1142：多返回收敛为单表达式）
     */
    private boolean matchesCurrentSchedule(String cron) {
        String[] p = parseCronFields(cron);
        return p != null && matchesCron(p, LocalDateTime.now(TimeZones.CN));
    }

    /**
     * 解析 6 位 Cron 字段；空白或字段数不足 6 返回 null（S1142 多返回收敛）
     */
    private String[] parseCronFields(String cron) {
        if (cron == null || cron.isBlank()) {
            return null;
        }
        String[] p = CRON_WHITESPACE_SPLIT.split(cron.trim());
        if (p.length != CRON_FIELD_COUNT) {
            return null;
        }
        return p;
    }

    /**
     * 判断时间是否命中 6 位 Cron（忽略秒字段，避免调度线程在 59 秒附近触发导致错过第 0 秒）
     * <p>S1067：原 4 个 && 链拆成「日内字段 + 日期字段」两级判定，短路语义保持。</p>
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static boolean matchesCron(String[] p, LocalDateTime time) {
        return matchesDayTime(p, time) && matchesDateFields(p, time);
    }

    /** Cron 日内字段（分/时/日）是否全部命中 */
    private static boolean matchesDayTime(String[] p, LocalDateTime time) {
        return matches(p[CRON_MINUTE_INDEX], time.getMinute())
                && matches(p[CRON_HOUR_INDEX], time.getHour())
                && matches(p[CRON_DAY_OF_MONTH_INDEX], time.getDayOfMonth());
    }

    /** Cron 日期字段（月/周）是否全部命中 */
    private static boolean matchesDateFields(String[] p, LocalDateTime time) {
        return matches(p[CRON_MONTH_INDEX], time.getMonthValue())
                && matches(p[CRON_DAY_OF_WEEK_INDEX], time.getDayOfWeek().getValue());
    }

    /**
     * 计算规则的下次执行时间（按分钟粒度向前探测，最多探测一年）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（next_run_time 此前从未写入，恒为 null）
    private LocalDateTime calculateNextRunTime(String cron) {
        String[] p = parseCronFields(cron);
        if (p == null) {
            return null;
        }
        LocalDateTime t = LocalDateTime.now(TimeZones.CN).withSecond(0).withNano(0).plusMinutes(1);
        for (int i = 0; i < CRON_PROBE_MAX_MINUTES; i++) {
            if (matchesCron(p, t)) {
                return t;
            }
            t = t.plusMinutes(1);
        }
        return null;
    }

    /**
     * 单个 Cron 字段匹配：通配符、问号、步进、区间步进、精确值（S2325 无实例状态改 static）
     */
    private static boolean matches(String expr, int value) {
        if ("*".equals(expr) || "?".equals(expr)) {
            return true;
        }
        Boolean stepped = tryMatchStepped(expr, value);
        if (stepped != null) {
            return stepped;
        }
        return Integer.parseInt(expr) == value;
    }

    /** 匹配步进表达式（星号斜杠 N 或 A/N）；非步进表达式返回 null 交给精确匹配（S1142 收敛） */
    private static Boolean tryMatchStepped(String expr, int value) {
        if (expr.startsWith("*/")) {
            return value % Integer.parseInt(expr.substring(2)) == 0;
        }
        if (expr.contains("/")) {
            String[] x = expr.split("/");
            int base = Integer.parseInt(x[0]);
            return value >= base && (value - base) % Integer.parseInt(x[1]) == 0;
        }
        return null;
    }

    /**
     * 手动立即执行指定规则
     *
     * @param ruleId 监控规则 ID
     * @throws IllegalArgumentException 规则不存在，或该规则正被其他节点/线程执行
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（同一规则正在执行时直接提示，不再并发跑两遍）
    public void executeNow(Long ruleId) {
        MonitorRule rule = monitorRuleMapper.selectById(ruleId);
        if (rule == null) {
            throw new IllegalArgumentException("监控规则不存在");
        }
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
                //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（SYSTEM 评估支路）
                rule.getAlertType()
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

            // 5. 记录日志（S1774/S864：三元与优先级拆为显式 if/else）
            int durationMs = (int) (System.currentTimeMillis() - ruleStartTime);
            rule.setLastRunTime(LocalDateTime.now(TimeZones.CN));
            String logStatus = buildLogStatus(status);
            String logMessage = buildLogMessage(evalResult, status);
            createLog(rule, logStatus, durationMs, logMessage);

            log.info("[executeRule] 执行成功：ruleId={}, result={}, 耗时={}ms", rule.getId(), status, durationMs);

            // 6. 执行成功清零错误计数
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（error_count 此前从不维护）
            monitorRuleMapper.resetErrorCount(rule.getId());

        } catch (Exception e) {
            log.error("[executeRule] 执行失败：ruleId={}, error={}", rule.getId(), e.getMessage(), e);
            createLog(rule, "ERROR", 0, e.getMessage());
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（error_count 此前从不累加）
            monitorRuleMapper.incrementErrorCount(rule.getId());
            //@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152：异常通知历史下沉 AlertDispatchService，
            // 原内部 try/catch 保留（S2221 收窄 RuntimeException）
            alertDispatchService.recordExecutionError(rule, e.getMessage());
        } finally {
            // 7. 更新状态为空闲，并回写下一次执行时间
            rule.setStatus(0); // 空闲
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
            rule.setNextRunTime(calculateNextRunTime(rule.getCronExpression()));
            updateRuleStatus(rule);
        }
    }

    /** 执行日志状态：触发命中用 TRIGGERED，否则 NORMAL（S1774/S864 三元拆分） */
    private static String buildLogStatus(String status) {
        if (STATUS_TRIGGERED.equals(status)) {
            return STATUS_TRIGGERED;
        }
        return "NORMAL";
    }

    /** 执行日志消息：命中条件明细或未命中提示（S1774/S864 三元拆分） */
    private static String buildLogMessage(ThresholdEvaluatorService.EvalResult evalResult, String status) {
        if (STATUS_TRIGGERED.equals(status)) {
            return "指标 " + evalResult.getMetricName() + " 值 " + evalResult.getTriggerValue()
                    + " " + evalResult.getOperator() + " " + evalResult.getExpectedValue() + " 命中告警条件";
        }
        return "指标值未命中告警条件";
    }

    /**
     * 处理告警触发事件（需求 5.9 告警管理：触发即生成告警事件，再按告警方式分发）
     * <p>ADV-152 S1200：事件落库与邮件分发下沉 AlertDispatchService（顺序与日志保持不变）。</p>
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（事件优先链路：先落告警事件，再分发邮箱/站内通知）
    private void handleAlertTrigger(MonitorRule rule, ThresholdEvaluatorService.EvalResult evalResult) {
        log.info("[handleAlertTrigger] 告警已触发：ruleId={}, metricName={}, value={}",
                rule.getId(), evalResult.getMetricName(), evalResult.getTriggerValue());
        alertDispatchService.dispatchAlert(rule, evalResult);
    }

    /**
     * 更新规则状态
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（同时回写 next_run_time）
    private void updateRuleStatus(MonitorRule rule) {
        LocalDateTime lastRunTime;
        if (rule.getLastRunTime() == null) {
            lastRunTime = LocalDateTime.now(TimeZones.CN);
        } else {
            lastRunTime = rule.getLastRunTime();
        }
        monitorRuleMapper.updateExecutionState(rule.getId(), lastRunTime,
                rule.getStatus(), rule.getNextRunTime());
    }

    /**
     * 创建监控日志（S109：ID 生成数字常量化）
     */
    private void createLog(MonitorRule rule, String status, Integer durationMs, String errorMessage) {
        MonitorLog logEntry = new MonitorLog();
        logEntry.setId(System.currentTimeMillis() * LOG_ID_MS_MULTIPLIER
                + ThreadLocalRandom.current().nextInt(LOG_ID_RANDOM_BOUND));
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
