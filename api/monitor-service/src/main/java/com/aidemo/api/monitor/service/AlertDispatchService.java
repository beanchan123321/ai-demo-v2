//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar：S1200 告警分发与异常通知下沉（SchedulerService 拆分新增类）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.MonitorAlertEventMapper;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 告警分发服务：从 SchedulerService 拆出的告警事件落库与通知分发职责（ADV-152 Sonar S1200 整改）。
 * <p>SchedulerService 原本同时承担规则调度与告警分发（依赖类数超标），拆出后调度器只负责
 * 执行编排；告警事件落库、站内标记、邮件通知分发与收件渠道解析集中在本类。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertDispatchService {

    /** 告警方式：邮件（默认兜底方式） */
    private static final String METHOD_EMAIL = "EMAIL";

    /** 告警方式：站内弹窗 */
    private static final String METHOD_SITE_POPUP = "SITE_POPUP";

    /** 告警方式：站内全局横幅 */
    private static final String METHOD_SITE_GLOBAL = "SITE_GLOBAL";

    /** 渠道类型：系统消息（天然接收向，无需 channelRole） */
    private static final String TYPE_SYSTEM_MESSAGE = "SYSTEM_MESSAGE";

    /** 渠道配置中的 channelRole 取值：接收方 */
    private static final String CHANNEL_ROLE_RECEIVE = "RECEIVE";

    /** 默认告警类型（旧规则数据为空时兜底） */
    private static final String ALERT_TYPE_DATASET = "DATASET";

    /** 渠道分页查询上限（S109 常量化，原字面量 1000） */
    private static final int CHANNEL_QUERY_LIMIT = 1000;

    private final MonitorAlertEventMapper alertEventMapper;
    private final NotificationChannelMapper notificationChannelMapper;
    private final NotificationService notificationService;
    private final MonitorRuleMapper monitorRuleMapper;
    private final ObjectMapper objectMapper;

    /** 告警分发结果：事件 ID 与通知是否真正发出 */
    record DispatchOutcome(Long eventId, boolean sent) {
    }

    /**
     * 处理告警触发：先落告警事件（审计与排障的唯一事实来源），再按告警方式分发邮件通知。
     */
    DispatchOutcome dispatchAlert(MonitorRule rule, ThresholdEvaluatorService.EvalResult evalResult) {
        String content = buildNotificationContent(rule, evalResult);
        List<String> methods = parseAlertMethods(rule.getAlertMethods());
        MonitorAlertEvent event = createAlertEvent(rule, evalResult, content, methods);
        alertEventMapper.insert(event);
        Long eventId = event.getId();
        log.info("[handleAlertTrigger] 告警事件已生成：eventId={}, ruleId={}, methods={}",
                eventId, rule.getId(), methods);
        if (!methods.contains(METHOD_EMAIL)) {
            return new DispatchOutcome(eventId, false);
        }
        boolean sent = sendEmailAlert(rule, evalResult, content, eventId);
        return new DispatchOutcome(eventId, sent);
    }

    /** 构建告警事件实体：站内方式未勾选时直接置已读，避免污染站内未读角标 */
    private MonitorAlertEvent createAlertEvent(MonitorRule rule, ThresholdEvaluatorService.EvalResult evalResult,
                                               String content, List<String> methods) {
        boolean hasSiteMethod = methods.contains(METHOD_SITE_POPUP) || methods.contains(METHOD_SITE_GLOBAL);
        MonitorAlertEvent event = new MonitorAlertEvent();
        event.setId(IdUtil.nextId());
        event.setRuleId(rule.getId());
        event.setRuleName(rule.getName());
        String alertType;
        if (rule.getAlertType() != null) {
            alertType = rule.getAlertType();
        } else {
            alertType = ALERT_TYPE_DATASET;
        }
        event.setAlertType(alertType);
        event.setMetricName(evalResult.getMetricName());
        event.setMetricField(evalResult.getMetricField());
        event.setOperator(evalResult.getOperator());
        event.setTriggerValue(evalResult.getTriggerValue());
        event.setExpectedValue(evalResult.getExpectedValue());
        event.setAlertMethods(rule.getAlertMethods());
        event.setAlertPosition(rule.getAlertPosition());
        event.setAlertLevel(rule.getAlertLevel());
        event.setNotificationContent(content);
        if (hasSiteMethod) {
            event.setSiteRead(0);
        } else {
            event.setSiteRead(1);
            event.setSiteReadTime(LocalDateTime.now(TimeZones.CN));
        }
        event.setTriggerTime(LocalDateTime.now(TimeZones.CN));
        return event;
    }

    /** 邮件通知分发：无渠道记录事件备注；发送失败/被抑制把原因写回告警事件 */
    private boolean sendEmailAlert(MonitorRule rule, ThresholdEvaluatorService.EvalResult evalResult,
                                   String content, Long eventId) {
        List<NotificationChannel> channels = getRuleReceiveChannels(rule);
        if (channels.isEmpty()) {
            log.warn("[handleAlertTrigger] 无启用的通知渠道：ruleId={}", rule.getId());
            alertEventMapper.appendNotificationNote(eventId, "通知未发送：规则未绑定可用的邮件接收渠道");
            return false;
        }
        NotificationService.SendOutcome outcome = notificationService.sendNotification(
                rule, channels, evalResult, content, null, eventId);
        if (outcome.sent()) {
            // 只有实际生成通知历史后才增加一次告警通知次数；达到上限时不增加。
            monitorRuleMapper.incrementNotificationCount(rule.getId());
            return true;
        }
        if (outcome.reason() != null) {
            // 发送失败/被抑制：把原因写回告警事件，页面详情一眼可见
            alertEventMapper.appendNotificationNote(eventId, "通知未送达：" + outcome.reason());
        }
        return false;
    }

    /**
     * 解析规则告警方式，空值按邮箱兜底
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    List<String> parseAlertMethods(String alertMethods) {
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
        } catch (JsonProcessingException e) {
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
        String normalized;
        if (level == null) {
            normalized = "";
        } else {
            normalized = level.toUpperCase(Locale.ROOT);
        }
        return switch (normalized) {
            case "HIGH" -> "紧急";
            case "LOW" -> "一般";
            default -> "重要";
        };
    }

    /**
     * 获取规则绑定的所有启用接收渠道
     */
    List<NotificationChannel> getRuleReceiveChannels(MonitorRule rule) {
        List<NotificationChannel> all = notificationChannelMapper.selectPage(null, null, null, 0, CHANNEL_QUERY_LIMIT);
        if (all == null || rule.getChannelIds() == null || rule.getChannelIds().isBlank()) {
            return new ArrayList<>();
        }
        try {
            Set<String> ids = parseChannelIds(rule.getChannelIds());
            return all.stream().filter(channel -> Integer.valueOf(1).equals(channel.getEnabled()))
                    .filter(channel -> ids.contains(String.valueOf(channel.getId())))
                    .filter(this::isReceiveChannel).toList();
        } catch (JsonProcessingException e) {
            log.warn("[getRuleReceiveChannels] 规则渠道绑定格式无效，ruleId={}", rule.getId());
            return new ArrayList<>();
        }
    }

    /** 渠道绑定 JSON 数组解析为去重集合 */
    private Set<String> parseChannelIds(String channelIdsJson) throws JsonProcessingException {
        Set<String> ids = new LinkedHashSet<>();
        var node = objectMapper.readTree(channelIdsJson);
        if (node.isArray()) {
            node.forEach(item -> ids.add(item.asText()));
        }
        return ids;
    }

    /**
     * 规则执行异常记录到通知历史（供调度器失败路径调用）。
     * <p>渠道解析失败时静默吞掉（与原 SchedulerService 内 try/catch 行为一致）。</p>
     */
    void recordExecutionError(MonitorRule rule, String errorMessage) {
        try {
            notificationService.recordExecutionError(rule, getRuleReceiveChannels(rule), errorMessage);
        } catch (RuntimeException recordError) {
            log.error("[executeRule] 异常通知历史写入失败：ruleId={}, error={}",
                    rule.getId(), recordError.getMessage(), recordError);
        }
    }

    /** 判定渠道是否为接收向渠道（S1142：多返回收敛，异常按非接收渠道处理保持原行为） */
    private boolean isReceiveChannel(NotificationChannel channel) {
        //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM_MESSAGE 渠道天然是接收向渠道，无需 channelRole）
        if (TYPE_SYSTEM_MESSAGE.equalsIgnoreCase(channel.getType())) {
            return true;
        }
        if (!METHOD_EMAIL.equalsIgnoreCase(channel.getType())) {
            return false;
        }
        return isEmailReceiveChannel(channel);
    }

    /** EMAIL 渠道判定：channelRole=RECEIVE 或配置了收件人字段（配置无效返回 false 保持原行为） */
    private boolean isEmailReceiveChannel(NotificationChannel channel) {
        try {
            Map<?, ?> config = objectMapper.readValue(channel.getConfig(), Map.class);
            return CHANNEL_ROLE_RECEIVE.equalsIgnoreCase(String.valueOf(config.get("channelRole")))
                    || config.containsKey("toEmails") || config.containsKey("toEmail");
        } catch (JsonProcessingException e) {
            return false;
        }
    }
}
