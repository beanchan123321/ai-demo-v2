//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
//@AI-GEN:2026-10-24 [MOD] by [GLM] CHB
//@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统级告警路由到预置规则：可配置/可停用，渠道分发复用规则配置）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S1141 预置规则查询 try 提取为独立方法
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar 整改：S126 通知分发 if/else if 补齐 else；S1142 渠道判定拆分；
// S1166/S2221 catch 收窄 JsonProcessingException 并补日志；S109 渠道查询上限常量化；S1774/S122/S864/S1941/S2325 语句整改（行为保持）
package com.aidemo.api.monitor.consumer;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.MonitorAlertEventMapper;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.api.monitor.service.NotificationService;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 外部系统告警事件消费者
 * 监听 monitor-alert-event 主题，把各服务上报的系统级告警（如日志死信）写入站内告警事件表，
 * 复用现有站内告警触达通道。
 *
 * 【2026-10-27 起按 rule_code 路由到系统预置规则】：alertType（如 DLQ_DEAD_LETTER）对应
 * monitor_rule.rule_code，规则存在时——
 *   - enabled=0 时整条告警丢弃（管理员可在规则列表停用，这就是"配置开关"）；
 *   - 等级/方式/位置取规则配置，事件挂真实 ruleId，规则列表可见、可改、不可删；
 *   - 规则绑定的通知渠道（如 SYSTEM_MESSAGE 系统消息）按 DATASET 规则同一链路分发。
 * 规则不存在时回退为旧的硬编码行为（ruleId=0 + alertType=SYSTEM 预置告警），
 * 保证未执行迁移 SQL 的环境不中断。
 *
 * 同源节流：死信风暴等场景下上游可能短时间投递大量同类告警（2026-10-24 部署事故
 * 曾产生 150+ 条重复站内告警刷屏），同 source+alertType+topic 5 分钟窗口内只落一条
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = "monitor-alert-event",
        consumerGroup = "monitor-alert-event-group"
)
public class MonitorAlertEventConsumer implements RocketMQListener<String> {

    /** 同源告警节流窗口（毫秒） */
    private static final long THROTTLE_WINDOW_MS = 5 * 60 * 1000L;

    /** 渠道分页查询上限（S109 常量化） */
    private static final int CHANNEL_QUERY_LIMIT = 1000;

    /** 渠道类型：系统消息（S1192 口径延续，接收向判定用） */
    private static final String TYPE_SYSTEM_MESSAGE = "SYSTEM_MESSAGE";

    /** 渠道类型：邮件（接收向判定用） */
    private static final String TYPE_EMAIL = "EMAIL";

    /** 渠道配置中的 channelRole 取值：接收方 */
    private static final String CHANNEL_ROLE_RECEIVE = "RECEIVE";

    private final MonitorAlertEventMapper monitorAlertEventMapper;
    private final MonitorRuleMapper monitorRuleMapper;
    private final NotificationChannelMapper notificationChannelMapper;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Long> lastSeenByKey = new ConcurrentHashMap<>();

    @Override
    public void onMessage(String message) {
        try {
            JsonNode node = objectMapper.readTree(message);
            String source = textOr(node.get("source"), "unknown");
            String alertType = textOr(node.get("alertType"), "SYSTEM_ALERT");
            String topic = textOr(node.get("topic"), "-");

            // 同源节流：窗口内的重复告警直接丢弃（进程重启会重置，可接受）
            String throttleKey = source + "|" + alertType + "|" + topic;
            long now = System.currentTimeMillis();
            Long last = lastSeenByKey.get(throttleKey);
            if (last != null && now - last < THROTTLE_WINDOW_MS) {
                log.info("系统告警同源节流({}ms 内重复)，丢弃: {}", THROTTLE_WINDOW_MS, throttleKey);
                return;
            }
            lastSeenByKey.put(throttleKey, now);

            // 按 rule_code 路由到系统预置规则（未迁移/规则被物理删除时为 null，走旧逻辑兜底）
            MonitorRule rule = lookupPresetRule(alertType);
            if (rule != null && !Integer.valueOf(1).equals(rule.getEnabled())) {
                log.info("预置规则已停用，丢弃系统告警: code={}, ruleId={}", alertType, rule.getId());
                return;
            }

            String content = textOr(node.get("content"), "");
            MonitorAlertEvent event = new MonitorAlertEvent();
            event.setId(IdUtil.nextId());
            String notificationContent = buildContent(source, alertType, topic, content);
            fillEventFields(event, rule, source, alertType, topic);
            event.setNotificationContent(notificationContent);
            event.setSiteRead(0);
            event.setTriggerTime(LocalDateTime.now(TimeZones.CN));

            monitorAlertEventMapper.insert(event);
            log.info("系统告警事件已落库: source={}, type={}, topic={}, ruleId={}", source, alertType, topic, event.getRuleId());

            // 预置规则绑定的通知渠道按 DATASET 规则同一链路分发（如 SYSTEM_MESSAGE 系统消息）
            if (rule != null) {
                dispatchChannels(rule, event, notificationContent);
            }
        } catch (Exception e) {
            log.error("处理系统告警事件失败: message={}, error={}", message, e.getMessage(), e);
            // 告警链路自身失败不能阻塞：打日志人工介入，不抛出避免无限重试
        }
    }

    /**
     * 填充告警事件字段：预置规则存在时取规则配置（方式/位置/等级空值兜底），
     * 规则缺失时保持旧的硬编码兜底行为（S1774 三元拆 if/else，字段取值不变）
     */
    private void fillEventFields(MonitorAlertEvent event, MonitorRule rule,
                                 String source, String alertType, String topic) {
        if (rule != null) {
            event.setRuleId(rule.getId());
            event.setRuleName(rule.getName());
            event.setAlertType("SYSTEM");
            event.setMetricName(rule.getName());
            event.setMetricField(alertType);
            event.setOperator(">=");
            event.setTriggerValue("1");
            event.setExpectedValue("0");
            event.setAlertMethods(ruleValueOr(rule.getAlertMethods(), "[\"SITE_POPUP\"]"));
            event.setAlertPosition(ruleValueOr(rule.getAlertPosition(), "TOP_RIGHT"));
            event.setAlertLevel(ruleValueOr(rule.getAlertLevel(), "HIGH"));
        } else {
            event.setRuleId(0L);
            event.setRuleName(source + " " + alertType);
            event.setAlertType("SYSTEM");
            event.setMetricName("system_alert");
            event.setMetricField(topic);
            event.setOperator(">=");
            event.setTriggerValue("1");
            event.setExpectedValue("0");
            event.setAlertMethods("[\"SITE_POPUP\"]");
            event.setAlertPosition("TOP_RIGHT");
            event.setAlertLevel("HIGH");
        }
    }

    /** 规则配置字段空值兜底（S1774：原三元改 if/else） */
    private String ruleValueOr(String value, String fallback) {
        if (value != null) {
            return value;
        }
        return fallback;
    }

    /** 按 rule_code 查系统预置规则；查询失败按回退处理（返回 null 走旧硬编码行为，不中断告警落库） */
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1141：内层 try 提取为独立方法（判定顺序与兜底语义不变）
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 S2221：catch 收窄为 DataAccessException（查询失败仍回退）
    private MonitorRule lookupPresetRule(String alertType) {
        try {
            return monitorRuleMapper.selectByRuleCode(alertType);
        } catch (DataAccessException e) {
            log.warn("按编码查询预置规则失败，回退硬编码行为: code={}, error={}", alertType, e.getMessage());
            return null;
        }
    }

    /**
     * 分发规则绑定的通知渠道（与 AlertDispatchService.getRuleReceiveChannels 同语义：
     * 启用 + 接收向渠道；SYSTEM_MESSAGE 亦为接收向）
     * <p>ADV-152 S126：sent / reason() 两分支补齐 else 块，行为不变。</p>
     */
    private void dispatchChannels(MonitorRule rule, MonitorAlertEvent event, String content) {
        try {
            if (rule.getChannelIds() == null || rule.getChannelIds().isBlank()) {
                return;
            }
            List<NotificationChannel> all = notificationChannelMapper.selectPage(
                    null, null, null, 0, CHANNEL_QUERY_LIMIT);
            if (all == null) {
                return;
            }
            List<NotificationChannel> channels = filterReceiveChannels(all, rule.getChannelIds());
            if (channels.isEmpty()) {
                return;
            }
            NotificationService.SendOutcome outcome =
                    notificationService.sendNotification(rule, channels, null, content, null, event.getId());
            if (outcome.sent()) {
                monitorRuleMapper.incrementNotificationCount(rule.getId());
            } else {
                if (outcome.reason() != null) {
                    monitorAlertEventMapper.appendNotificationNote(event.getId(), "系统告警通知未发送：" + outcome.reason());
                }
            }
        } catch (Exception e) {
            log.error("系统告警渠道分发失败: ruleId={}, error={}", rule.getId(), e.getMessage(), e);
        }
    }

    /** 绑定 ID 数组解析并过滤出启用中的接收向渠道 */
    private List<NotificationChannel> filterReceiveChannels(List<NotificationChannel> all, String channelIdsJson)
            throws JsonProcessingException {
        List<String> boundIds = new ArrayList<>();
        JsonNode ids = objectMapper.readTree(channelIdsJson);
        if (ids.isArray()) {
            ids.forEach(item -> boundIds.add(item.asText()));
        }
        return all.stream()
                .filter(ch -> Integer.valueOf(1).equals(ch.getEnabled()))
                .filter(ch -> boundIds.contains(String.valueOf(ch.getId())))
                .filter(this::isReceiveChannel)
                .toList();
    }

    /**
     * 判定渠道是否为接收向渠道（S1142：拆分后主判定仅 1 个 return）
     */
    private boolean isReceiveChannel(NotificationChannel channel) {
        return isReceiveEmailOrSystemChannel(channel);
    }

    /** 系统消息渠道天然接收向；邮件渠道看配置；其他类型非接收向 */
    private boolean isReceiveEmailOrSystemChannel(NotificationChannel channel) {
        if (TYPE_SYSTEM_MESSAGE.equalsIgnoreCase(channel.getType())) {
            return true;
        }
        if (!TYPE_EMAIL.equalsIgnoreCase(channel.getType())) {
            return false;
        }
        return isEmailReceiveChannel(channel);
    }

    /** EMAIL 渠道判定：channelRole=RECEIVE 或配置了收件人字段（解析失败补日志并按非接收渠道处理，S1166） */
    private boolean isEmailReceiveChannel(NotificationChannel channel) {
        try {
            String configJson = channel.getConfig();
            if (configJson == null) {
                configJson = "{}";
            }
            JsonNode config = objectMapper.readTree(configJson);
            return CHANNEL_ROLE_RECEIVE.equalsIgnoreCase(textOr(config.get("channelRole"), ""))
                    || config.has("toEmails") || config.has("toEmail");
        } catch (JsonProcessingException e) {
            log.warn("渠道配置解析失败，按非接收渠道处理: channelId={}, error={}", channel.getId(), e.getMessage());
            return false;
        }
    }

    /** 通知摘要：内容为空只留汇总，非空追加原始消息（S1774/S864：三元与优先级拆 if/else） */
    private static String buildContent(String source, String alertType, String topic, String content) {
        String summary = String.format("[%s/%s] 主题 %s 出现死信消息，日志流水可能丢失，需人工核查。",
                source, alertType, topic);
        if (content == null || content.isEmpty()) {
            return summary;
        }
        return summary + " 原始消息: " + content;
    }

    /** 节点文本兜底（S1774：三元拆 if/else） */
    private String textOr(JsonNode node, String defaultValue) {
        if (node != null && !node.isNull() && !node.asText().isEmpty()) {
            return node.asText();
        }
        return defaultValue;
    }
}